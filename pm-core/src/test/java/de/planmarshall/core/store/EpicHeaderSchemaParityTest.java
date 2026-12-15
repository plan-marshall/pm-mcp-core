/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.EpicHeader.CompletionReview;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.SourceKind;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicHeader.Verdict;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The epic header's record and codecs keep parity with the schema files {@code epic.schema.json} and
 * {@code epic-intent-v1.schema.json} of {@code store-schemas/04}: both codecs' members and required members are their
 * files' in order, the members of a source and a workstream are the header file's items', every enumeration is the
 * header file's closed set, the format version is its constant, every length and numeric bound of both records is
 * asserted in both directions against the file, the three identifier and digest patterns are the header file's
 * character for character, and every document the codecs write validates — the intent through the cross-file
 * {@code $ref}, which the registry resolves from the compiled intent schema.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Epic header schema parity")
class EpicHeaderSchemaParityTest {

    /** The class-path locations of the schema files are the contract. */
    private static final String HEADER = "de/planmarshall/core/store/epic.schema.json";
    private static final String INTENT = "de/planmarshall/core/store/epic-intent-v1.schema.json";

    private static Map<?, ?> schema() {
        return SchemaParity.load(HEADER);
    }

    private static Map<?, ?> itemSchema(String member) {
        return SchemaParity.object(SchemaParity.member(schema(), member).get("items"));
    }

    private static Map<?, ?> intentSchema() {
        return SchemaParity.load(INTENT);
    }

    private static Map<?, ?> completionReviewSchema() {
        var branches = SchemaParity.array(SchemaParity.member(schema(), "completion_review").get("oneOf"));
        return branches.stream().map(SchemaParity::object)
                .filter(branch -> branch.containsKey("properties")).findFirst().orElseThrow();
    }

    private static List<String> items(int count, int length) {
        return Collections.nCopies(count, "x".repeat(length));
    }

    private static EpicHeader header() {
        return CoreGenerators.epicHeaders().next();
    }

    private static EpicHeader.EpicHeaderBuilder copyOf(EpicHeader header) {
        return EpicHeader.builder()
                .formatVersion(header.formatVersion())
                .epicId(header.epicId())
                .title(header.title())
                .createdAt(header.createdAt())
                .sources(header.sources())
                .intent(header.intent())
                .workstreams(header.workstreams())
                .parallelizationScope(header.parallelizationScope())
                .autoStart(header.autoStart())
                .overlapMaxFiles(header.overlapMaxFiles())
                .lifecycle(header.lifecycle())
                .terminalReason(header.terminalReason())
                .archivedAt(header.archivedAt())
                .completionReview(header.completionReview());
    }

    private static Pattern pattern(Map<?, ?> schema, String member) {
        return Pattern.compile(String.valueOf(SchemaParity.member(schema, member).get("pattern")));
    }

    @Test
    @DisplayName("the codec's members and required members are the file's, in schema order")
    void members() {
        var schema = schema();

        assertAll("the members",
                () -> assertFalse(SchemaParity.properties(schema).isEmpty(), "the file declares its members"),
                () -> assertEquals(EpicHeaderCodec.MEMBERS, SchemaParity.properties(schema),
                        "the codec members are the file's in order"),
                () -> assertEquals(EpicHeaderCodec.REQUIRED, SchemaParity.required(schema),
                        "the required members are the file's in order"),
                () -> assertEquals(EpicHeaderCodec.MEMBERS.size(), EpicHeaderCodec.REQUIRED.size(),
                        "the header requires every member"),
                () -> assertEquals(EpicHeaderCodec.SOURCE_MEMBERS,
                        SchemaParity.properties(itemSchema("sources")),
                        "the source members are the file's in order"),
                () -> assertEquals(EpicHeaderCodec.WORKSTREAM_MEMBERS,
                        SchemaParity.properties(itemSchema("workstreams")),
                        "the workstream members are the file's in order"),
                () -> assertEquals(EpicHeaderCodec.COMPLETION_REVIEW_MEMBERS,
                        SchemaParity.properties(completionReviewSchema()),
                        "the completion review members are the file's in order"));
    }

    @Test
    @DisplayName("the codec's members are reported against a changed file, and the reverse")
    void memberNegativeControls() {
        var document = EpicHeaderCodec.MEMBERS;

        assertAll("the member comparison",
                () -> assertTrue(SchemaParity.withFileOnly(document, schema(), "synthetic_member")
                        .contains("file-only:synthetic_member"), "a member only the file has is reported"),
                () -> assertTrue(SchemaParity.withRecordOnly(document, schema(), "title")
                        .contains("record-only:title"), "a member only the record has is reported"));
    }

    @Test
    @DisplayName("every enumeration is the file's closed set")
    void enumerations() {
        var schema = schema();
        var sources = itemSchema("sources");

        assertAll("the enumerations",
                () -> assertEquals(SchemaParity.wireNames(SourceKind.values(), SourceKind::wireName),
                        SchemaParity.enumOf(sources, "kind"), "the source kinds are the file's"),
                () -> assertEquals(SchemaParity.wireNames(Lifecycle.values(), Lifecycle::wireName),
                        SchemaParity.enumOf(schema, "lifecycle"), "the lifecycles are the file's"),
                () -> assertEquals(SchemaParity.wireNames(TerminalReason.values(), TerminalReason::wireName),
                        SchemaParity.enumOf(schema, "terminal_reason"), "the terminal reasons are the file's"),
                () -> assertEquals(SchemaParity.wireNames(Verdict.values(), Verdict::wireName),
                        SchemaParity.enumOf(completionReviewSchema(), "verdict"),
                        "the completion review verdicts are the file's"));
    }

    @Test
    @DisplayName("the format version is the file's constant")
    void formatVersion() {
        assertEquals(EpicHeader.FORMAT_VERSION, SchemaParity.bound(
                        SchemaParity.member(schema(), "format_version"), "const"),
                "the record's format version is the file's");
    }

    @Test
    @DisplayName("the length and numeric bounds are the file's")
    void bounds() {
        var header = header();
        var title = SchemaParity.member(schema(), "title");
        var workstreamTitle = SchemaParity.member(itemSchema("workstreams"), "title");
        var order = SchemaParity.member(itemSchema("workstreams"), "order");
        var parallelizationScope = SchemaParity.member(schema(), "parallelization_scope");
        var overlapMaxFiles = SchemaParity.member(schema(), "overlap_max_files");
        var reference = SchemaParity.member(itemSchema("sources"), "reference");
        var sourceId = SchemaParity.member(itemSchema("sources"), "source_id");
        var workstream = header.workstreams().getFirst();
        var source = header.sources().getFirst();
        var referenceLength = SchemaParity.bound(reference, "maxLength");
        var sourceIdLength = SchemaParity.bound(sourceId, "minLength");

        assertAll("the bounds",
                () -> assertDoesNotThrow(() -> copyOf(header)
                                .title("x".repeat(SchemaParity.bound(title, "maxLength"))).build(),
                        "a title at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).title("x".repeat(SchemaParity.bound(title, "maxLength") + 1)).build(),
                        "a title above the file's ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).title("x".repeat(SchemaParity.bound(title, "minLength") - 1)).build(),
                        "a title below the file's floor is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).workstreams(List.of(new EpicHeader.Workstream(workstream.workstreamId(),
                                "x".repeat(SchemaParity.bound(workstreamTitle, "maxLength") + 1),
                                workstream.order()))).build(),
                        "a workstream title above the file's ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).workstreams(List.of(new EpicHeader.Workstream(workstream.workstreamId(),
                                workstream.title(), SchemaParity.bound(order, "maximum") + 1))).build(),
                        "a workstream order above the file's ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).workstreams(List.of(new EpicHeader.Workstream(workstream.workstreamId(),
                                "x".repeat(SchemaParity.bound(workstreamTitle, "minLength") - 1),
                                workstream.order()))).build(),
                        "a workstream title below the file's floor is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).workstreams(List.of(new EpicHeader.Workstream(workstream.workstreamId(),
                                workstream.title(), SchemaParity.bound(order, "minimum") - 1))).build(),
                        "a workstream order below the file's floor is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).parallelizationScope(
                                SchemaParity.bound(parallelizationScope, "minimum") - 1).build(),
                        "a scope below the file's floor is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(header).overlapMaxFiles(
                                SchemaParity.bound(overlapMaxFiles, "minimum") - 1).build(),
                        "an overlap bound below the file's floor is refused"),
                () -> assertDoesNotThrow(() -> new EpicHeader.Source(source.sourceId(), source.kind(),
                                "x".repeat(referenceLength), source.digest()),
                        "a reference at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicHeader.Source(source.sourceId(), source.kind(),
                                "x".repeat(referenceLength + 1), source.digest()),
                        "a reference above the file's ceiling is refused"),
                () -> assertDoesNotThrow(() -> new EpicHeader.Source("s".repeat(sourceIdLength), source.kind(),
                                null, source.digest()),
                        "a source_id at the file's floor is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicHeader.Source("s".repeat(sourceIdLength - 1), source.kind(), null,
                                source.digest()),
                        "a source_id below the file's floor is refused"));
    }

    @Test
    @DisplayName("the identifier and digest patterns are the file's, character for character")
    void patterns() {
        var header = header();
        var source = header.sources().getFirst();
        var workstream = header.workstreams().getFirst();

        assertAll("the patterns",
                () -> assertEquals(pattern(schema(), "epic_id").pattern(), EpicHeader.EPIC_ID.pattern(),
                        "the record's epic_id pattern is the file's"),
                () -> assertEquals(pattern(itemSchema("workstreams"), "workstream_id").pattern(),
                        EpicHeader.WORKSTREAM_ID.pattern(), "the record's workstream_id pattern is the file's"),
                () -> assertEquals(pattern(itemSchema("sources"), "digest").pattern(), EpicHeader.DIGEST.pattern(),
                        "the record's digest pattern is the file's"),
                () -> assertTrue(EpicHeader.EPIC_ID.matcher(header.epicId()).matches(),
                        "the generated epic_id matches the record's pattern"),
                () -> assertTrue(EpicHeader.WORKSTREAM_ID.matcher(workstream.workstreamId()).matches(),
                        "the generated workstream_id matches the record's pattern"),
                () -> assertTrue(EpicHeader.DIGEST.matcher(source.digest()).matches(),
                        "the generated digest matches the record's pattern"));
    }

    @Test
    @DisplayName("the intent reference names the intent file's id")
    void intentReference() {
        var intent = SchemaParity.object(SchemaParity.member(schema(), "intent"));
        var reference = SchemaParity.array(intent.get("oneOf")).getLast();

        assertEquals(SchemaParity.load(INTENT).get("$id"),
                SchemaParity.object(reference).get("$ref"), "the intent reference is the intent file's id");
    }

    @Test
    @DisplayName("the intent codec's members and required members are the intent file's")
    void intentMembers() {
        var schema = intentSchema();

        assertAll("the intent members",
                () -> assertEquals(EpicIntentCodec.MEMBERS, SchemaParity.properties(schema),
                        "the intent members are the file's in order"),
                () -> assertEquals(EpicIntentCodec.REQUIRED, SchemaParity.required(schema),
                        "the intent required members are the file's in order"));
    }

    @Test
    @DisplayName("the intent's length and numeric bounds are the intent file's")
    void intentBounds() {
        var schema = intentSchema();
        var destination = SchemaParity.member(schema, "destination");
        var doneWhen = SchemaParity.member(schema, "done_when");
        var nonGoals = SchemaParity.member(schema, "non_goals");
        var notYetSpecified = SchemaParity.member(schema, "not_yet_specified");
        var doneWhenItem = SchemaParity.object(doneWhen.get("items"));
        var nonGoalItem = SchemaParity.object(nonGoals.get("items"));
        var notYetItem = SchemaParity.object(notYetSpecified.get("items"));
        var validDoneWhen = items(SchemaParity.bound(doneWhen, "minItems"),
                SchemaParity.bound(doneWhenItem, "minLength"));
        var validNonGoals = items(SchemaParity.bound(nonGoals, "minItems"),
                SchemaParity.bound(nonGoalItem, "minLength"));
        var destinationFloor = SchemaParity.bound(destination, "minLength");
        var destinationCeiling = SchemaParity.bound(destination, "maxLength");
        var doneWhenFloor = SchemaParity.bound(doneWhen, "minItems");
        var doneWhenCeiling = SchemaParity.bound(doneWhen, "maxItems");
        var nonGoalFloor = SchemaParity.bound(nonGoals, "minItems");
        var nonGoalCeiling = SchemaParity.bound(nonGoals, "maxItems");
        var notYetCeiling = SchemaParity.bound(notYetSpecified, "maxItems");

        assertAll("the intent's bounds",
                () -> assertDoesNotThrow(() -> new EpicIntent("d".repeat(destinationFloor), validDoneWhen,
                        validNonGoals, List.of(), List.of()), "a destination at the floor is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(destinationFloor - 1), validDoneWhen, validNonGoals,
                                List.of(), List.of()), "a destination below the floor is refused"),
                () -> assertDoesNotThrow(() -> new EpicIntent("d".repeat(destinationCeiling), validDoneWhen,
                        validNonGoals, List.of(), List.of()), "a destination at the ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(destinationCeiling + 1), validDoneWhen, validNonGoals,
                                List.of(), List.of()), "a destination above the ceiling is refused"),
                () -> assertDoesNotThrow(() -> new EpicIntent("d".repeat(destinationFloor),
                        items(doneWhenFloor, SchemaParity.bound(doneWhenItem, "minLength")), validNonGoals,
                        List.of(), List.of()), "the fewest done-when checks are accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(destinationFloor),
                                items(doneWhenFloor - 1, SchemaParity.bound(doneWhenItem, "minLength")),
                                validNonGoals, List.of(), List.of()), "fewer done-when checks are refused"),
                () -> assertDoesNotThrow(() -> new EpicIntent("d".repeat(destinationFloor),
                        items(doneWhenCeiling, SchemaParity.bound(doneWhenItem, "maxLength")), validNonGoals,
                        List.of(), List.of()), "the most done-when checks are accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(destinationFloor),
                                items(doneWhenCeiling + 1, SchemaParity.bound(doneWhenItem, "minLength")),
                                validNonGoals, List.of(), List.of()), "more done-when checks are refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(destinationFloor),
                                items(doneWhenFloor, SchemaParity.bound(doneWhenItem, "minLength") - 1),
                                validNonGoals, List.of(), List.of()), "a done-when check below the floor is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(destinationFloor),
                                items(doneWhenFloor, SchemaParity.bound(doneWhenItem, "maxLength") + 1),
                                validNonGoals, List.of(), List.of()), "a done-when check above the ceiling is refused"),
                () -> assertDoesNotThrow(() -> new EpicIntent("d".repeat(destinationFloor), validDoneWhen,
                        items(nonGoalFloor, SchemaParity.bound(nonGoalItem, "minLength")), List.of(),
                        List.of()), "the fewest non-goals are accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(destinationFloor), validDoneWhen,
                                items(nonGoalFloor - 1, SchemaParity.bound(nonGoalItem, "minLength")), List.of(),
                                List.of()), "fewer non-goals than the file allows are refused"),
                () -> assertDoesNotThrow(() -> new EpicIntent("d".repeat(destinationFloor), validDoneWhen,
                        items(nonGoalCeiling, SchemaParity.bound(nonGoalItem, "maxLength")), List.of(),
                        List.of()), "the most non-goals are accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(destinationFloor), validDoneWhen,
                                items(nonGoalCeiling + 1, SchemaParity.bound(nonGoalItem, "minLength")), List.of(),
                                List.of()), "more non-goals than the file allows are refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(destinationFloor), validDoneWhen,
                                items(nonGoalFloor, SchemaParity.bound(nonGoalItem, "minLength") - 1), List.of(),
                                List.of()), "a non-goal below the floor is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(destinationFloor), validDoneWhen,
                                items(nonGoalFloor, SchemaParity.bound(nonGoalItem, "maxLength") + 1), List.of(),
                                List.of()), "a non-goal above the ceiling is refused"),
                () -> assertDoesNotThrow(() -> new EpicIntent("d".repeat(destinationFloor), validDoneWhen,
                        validNonGoals, items(notYetCeiling, SchemaParity.bound(notYetItem, "maxLength")),
                        List.of()), "the most not-yet-specified items are accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(destinationFloor), validDoneWhen, validNonGoals,
                                items(notYetCeiling + 1, SchemaParity.bound(notYetItem, "minLength")), List.of()),
                        "more not-yet-specified items are refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(destinationFloor), validDoneWhen, validNonGoals,
                                items(1, SchemaParity.bound(notYetItem, "minLength") - 1), List.of()),
                        "a not-yet-specified item below the floor is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(destinationFloor), validDoneWhen, validNonGoals,
                                items(1, SchemaParity.bound(notYetItem, "maxLength") + 1), List.of()),
                        "a not-yet-specified item above the ceiling is refused"));
    }

    @Test
    @DisplayName("the source claim bounds are the intent file's")
    void sourceClaimBounds() {
        var claims = SchemaParity.member(intentSchema(), "source_claims");
        var claim = SchemaParity.object(SchemaParity.object(claims.get("items")).get("properties"));
        var claimLength = SchemaParity.object(claim.get("claim"));
        var reasonLength = SchemaParity.object(claim.get("reason"));
        var maxClaims = SchemaParity.bound(claims, "maxItems");
        var claimFloor = SchemaParity.bound(claimLength, "minLength");
        var claimCeiling = SchemaParity.bound(claimLength, "maxLength");
        var reasonCeiling = SchemaParity.bound(reasonLength, "maxLength");
        var validDoneWhen = items(3, 10);
        var validNonGoals = items(1, 5);
        // "dropped" is the landed_in wire value that records a claim placed nowhere.
        var validClaim = new EpicIntent.SourceClaim("c".repeat(claimFloor), "dropped", "r");
        var atCeiling = new EpicIntent.SourceClaim("c".repeat(claimCeiling), "dropped", "r".repeat(reasonCeiling));

        var sourceClaims = SchemaParity.member(intentSchema(), "source_claims");
        var sourceClaimItem = SchemaParity.object(sourceClaims.get("items"));
        var landedIn = SchemaParity.object(SchemaParity.object(sourceClaimItem.get("properties")).get("landed_in"));
        var landedFloor = SchemaParity.bound(landedIn, "minLength");
        var landedCeiling = SchemaParity.bound(landedIn, "maxLength");

        assertAll("the source claim bounds",
                () -> assertEquals(EpicIntentCodec.SOURCE_CLAIM_MEMBERS,
                        SchemaParity.properties(sourceClaimItem),
                        "the source claim item members are the file's in order"),
                () -> assertEquals(List.of("claim", "landed_in", "reason"),
                        SchemaParity.required(sourceClaimItem),
                        "the source claim item requires the file's members"),
                () -> assertDoesNotThrow(() -> new EpicIntent.SourceClaim("c".repeat(5), "d".repeat(landedFloor),
                        null), "a landed_in at the floor is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent.SourceClaim("c".repeat(5), "", null),
                        "a landed_in below the floor is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent.SourceClaim("c".repeat(5), "d".repeat(landedCeiling + 1), null),
                        "a landed_in above the ceiling is refused"),
                () -> assertDoesNotThrow(() -> new EpicIntent("d".repeat(10), validDoneWhen, validNonGoals,
                                List.of(), Collections.nCopies(maxClaims, validClaim)),
                        "the most source claims are accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(10), validDoneWhen, validNonGoals, List.of(),
                                Collections.nCopies(maxClaims + 1, validClaim)),
                        "more source claims than the file allows are refused"),
                () -> assertDoesNotThrow(() -> new EpicIntent("d".repeat(10), validDoneWhen, validNonGoals,
                                List.of(), List.of(atCeiling)),
                        "a claim and reason at the ceiling are accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(10), validDoneWhen, validNonGoals, List.of(),
                                List.of(new EpicIntent.SourceClaim("c".repeat(claimFloor - 1), "dropped", null))),
                        "a claim below the floor is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(10), validDoneWhen, validNonGoals, List.of(),
                                List.of(new EpicIntent.SourceClaim("c".repeat(claimCeiling + 1), "dropped", null))),
                        "a claim above the ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent("d".repeat(10), validDoneWhen, validNonGoals, List.of(),
                                List.of(new EpicIntent.SourceClaim(validClaim.claim(), "dropped",
                                        "r".repeat(reasonCeiling + 1)))),
                        "a reason above the ceiling is refused"));
    }

    @Test
    @DisplayName("every document the codec writes validates, the intent through its reference")
    void writtenDocumentsAreValid() {
        var header = header();
        var terminal = header.terminated(TerminalReason.COMPLETED, Instant.parse("2026-12-10T09:00:00Z"));
        var reviewAt = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        var reviewed = copyOf(header)
                .completionReview(new CompletionReview(reviewAt, Verdict.COMPLETE))
                .build();
        var withContinue = copyOf(header)
                .completionReview(new CompletionReview(reviewAt, Verdict.CONTINUE))
                .build();
        var withoutIntent = copyOf(header).intent(null).lifecycle(Lifecycle.DECOMPOSING).build();
        var severalSources = copyOf(header).sources(List.of(
                new EpicHeader.Source("source-1", SourceKind.ISSUE, "https://example.org/issues/1",
                        StoreDigest.of("one".getBytes(UTF_8)).sha256()),
                new EpicHeader.Source("source-2", SourceKind.LESSON, "lesson-x",
                        StoreDigest.of("two".getBytes(UTF_8)).sha256()))).workstreams(List.of()).build();
        var validator = validator();

        assertAll("the written documents",
                () -> assertValid(validator, EpicHeaderCodec.write(header)),
                () -> assertValid(validator, EpicHeaderCodec.write(terminal)),
                () -> assertValid(validator, EpicHeaderCodec.write(reviewed)),
                () -> assertValid(validator, EpicHeaderCodec.write(withContinue)),
                () -> assertValid(validator, EpicHeaderCodec.write(withoutIntent)),
                () -> assertValid(validator, EpicHeaderCodec.write(severalSources)),
                () -> assertValid(intentValidator(), EpicIntentCodec.write(CoreGenerators.epicIntents().next())));
    }

    /** The intent schema is registered under its id, so the registry resolves the header's {@code $ref} from it. */
    private static Schema validator() {
        return SchemaValidation.compileResolving(Map.of(intentId(), SchemaResource.text(INTENT)),
                SchemaResource.text(HEADER));
    }

    private static Schema intentValidator() {
        return SchemaValidation.compile(SchemaResource.text(INTENT));
    }

    private static String intentId() {
        return String.valueOf(SchemaParity.load(INTENT).get("$id"));
    }

    private static void assertValid(Schema validator, byte[] document) {
        var written = new String(document, UTF_8);
        var violations = SchemaValidation.validate(validator, written).stream()
                .map(violation -> violation + " in " + written).toList();

        assertEquals(List.of(), violations, "the written document has no schema violation");
    }
}
