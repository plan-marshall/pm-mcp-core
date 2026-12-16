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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;
import de.planmarshall.core.store.ChangeLedgerRecord.Expect;
import de.planmarshall.core.store.ChangeLedgerRecord.ExpectResult;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;

/**
 * The change-ledger record keeps parity with {@code store-schemas/04}: the members the codec writes are exactly the
 * file's members, its required members are the file's, every enumeration is the file's closed set, and the two negative
 * controls prove the comparison reports a member only one side has.
 * <p>
 * The match is EXACT: since PLAN-V2-192 the file declares neither {@code criterion} nor {@code red_tests}, and the
 * build row carries {@code head}, {@code dirty_paths}, {@code test_files} and {@code failed_tests}, so no member drift
 * is pinned any more.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertAll entry builds its value under test in the assertion, by design
@DisplayName("Change ledger record schema parity")
class ChangeLedgerSchemaParityTest {

    private static final String RESOURCE = "de/planmarshall/core/store/change-ledger-record.schema.json";

    /** Contract: a worktree hash is 64 lower-case hex digits; the value behind the shape is drawn. */
    private static String digest() {
        return "%064x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
    }

    /** Contract: a commit id is 40 lower-case hex digits; the value behind the shape is drawn. */
    private static String commit() {
        return "%040x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
    }

    private static Instant recordedAt() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    private static byte[] written() {
        return ChangeLedgerCodec.write(ChangeLedgerRecord.builder().kind(Kind.CHANGE).worktreeSha(digest())
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).changedPaths(List.of("a.txt"))
                .commitSha(commit()).changeOrigin(ChangeOrigin.PLAN_CHANGE)
                .recordedAt(recordedAt()).build());
    }

    private static String path() {
        return "pm-core/src/test/java/" + Generators.letterStrings(3, 10).next() + ".java";
    }

    private static byte[] writtenBuildRow() {
        return ChangeLedgerCodec.write(ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(digest())
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).gateKind("quality-gate")
                .outcome(Outcome.SUCCEEDED).head(commit()).dirtyPaths(List.of(path()))
                .testFiles(List.of(new ChangeLedgerRecord.TestFile(path(), digest())))
                .failedTests(List.of(Generators.letterStrings(3, 12).next())).recordedAt(recordedAt()).build());
    }

    @Test
    @DisplayName("the record's members are exactly its file's members")
    void recordMembers() {
        var schema = SchemaParity.load(RESOURCE);
        var diffs = new TreeSet<>(SchemaParity.memberDiffs(SchemaParity.members(written()), schema));

        assertEquals(new TreeSet<String>(), diffs, "the record's members should equal the file's");
    }

    @Test
    @DisplayName("a commit row's members are exactly its file's members")
    void commitRowMembers() {
        var schema = SchemaParity.load(RESOURCE);
        var written = ChangeLedgerCodec.write(ChangeLedgerRecord.builder().kind(Kind.COMMIT).worktreeSha(digest())
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).commitSha(commit())
                .changedPaths(List.of("a.txt")).changeOrigin(ChangeOrigin.PLAN_CHANGE)
                .recordedAt(recordedAt()).build());

        var diffs = new TreeSet<>(SchemaParity.memberDiffs(SchemaParity.members(written), schema));

        assertEquals(new TreeSet<String>(), diffs, "a commit row should carry exactly the file's members");
    }

    @Test
    @DisplayName("a build row's members are exactly its file's members")
    void buildRowMembers() {
        var schema = SchemaParity.load(RESOURCE);
        var diffs = new TreeSet<>(SchemaParity.memberDiffs(SchemaParity.members(writtenBuildRow()), schema));

        assertEquals(new TreeSet<String>(), diffs, "a build row should carry exactly the file's members");
    }

    @Test
    @DisplayName("the required members of a test file are the schema's")
    void fileRequiredMembers() {
        var schema = SchemaParity.load(RESOURCE);
        var items = SchemaParity.object(SchemaParity.member(schema, "test_files").get("items"));

        assertEquals(ChangeLedgerCodec.TEST_FILE_REQUIRED, SchemaParity.required(items),
                "the test file's required members should be the schema's");
    }

    @Test
    @DisplayName("the nested members of a test file are the schema's")
    void fileNestedMembersMatchSchema() {
        var schema = SchemaParity.load(RESOURCE);
        var items = SchemaParity.object(SchemaParity.member(schema, "test_files").get("items"));
        var writtenTestFiles = SchemaParity.array(SchemaParity.document(writtenBuildRow()).get("test_files"));
        var writtenTestFile = SchemaParity.object(writtenTestFiles.getFirst());

        assertEquals(new TreeSet<>(SchemaParity.properties(items)),
                new TreeSet<>(SchemaParity.members(writtenTestFile)),
                "the nested test file members should equal the schema's");
    }

    @Test
    @DisplayName("the patterns of head and diff_digest are the wire contract")
    void headAndDiffDigestPatternsMatchTheContract() {
        var schema = SchemaParity.load(RESOURCE);
        var testFileItems = SchemaParity.object(SchemaParity.member(schema, "test_files").get("items"));
        var testFileProperties = SchemaParity.object(testFileItems.get("properties"));

        assertAll("the digest patterns are the wire contract",
                () -> assertEquals("^[0-9a-f]{40}$", SchemaParity.member(schema, "head").get("pattern"),
                        "head's schema pattern stays the 40-hex commit grammar"),
                () -> assertEquals("^[0-9a-f]{64}$",
                        SchemaParity.object(testFileProperties.get("diff_digest")).get("pattern"),
                        "diff_digest's schema pattern stays the 64-hex SHA-256 grammar"));
    }

    @Test
    @DisplayName("the required members of the record are the file's required members")
    void recordRequiredMembers() {
        var schema = SchemaParity.load(RESOURCE);

        assertAll(
                () -> assertFalse(SchemaParity.required(schema).isEmpty(), "the schema declares required members"),
                () -> assertEquals(Set.copyOf(SchemaParity.required(schema)),
                        SchemaParity.requiredByCodec(written(), ChangeLedgerCodec::read),
                        "the required record members should match"));
    }

    @Test
    @DisplayName("the record refuses a duration below the file's minimum")
    void recordLimits() {
        var schema = SchemaParity.load(RESOURCE);
        var minimum = SchemaParity.bound(SchemaParity.member(schema, "duration_ms"), "minimum");

        assertAll(
                () -> assertEquals(0, minimum, "the file's duration minimum stays 0"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(digest())
                                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).durationMs(-1L)
                                .recordedAt(recordedAt()).build(),
                        "the record should refuse a negative duration"));
    }

    @Test
    @DisplayName("the enumerations of the record are the file's closed sets")
    void recordEnumerations() {
        var schema = SchemaParity.load(RESOURCE);

        assertAll(
                () -> assertEquals(SchemaParity.enumOf(schema, "kind"),
                        SchemaParity.wireNames(Kind.values(), Kind::wireName),
                        "the kinds should equal the schema enum"),
                () -> assertEquals(SchemaParity.enumOf(schema, "outcome"),
                        SchemaParity.wireNames(Outcome.values(), Outcome::wireName),
                        "the outcomes should equal the schema enum"),
                () -> assertEquals(SchemaParity.enumOf(schema, "change_origin"),
                        SchemaParity.wireNames(ChangeOrigin.values(), ChangeOrigin::wireName),
                        "the change origins should equal the schema enum"),
                () -> assertEquals(SchemaParity.enumOf(schema, "expect"),
                        SchemaParity.wireNames(Expect.values(), Expect::wireName),
                        "the expectations should equal the schema enum"),
                () -> assertEquals(SchemaParity.enumOf(schema, "expect_result"),
                        SchemaParity.wireNames(ExpectResult.values(), ExpectResult::wireName),
                        "the expectation results should equal the schema enum"),
                () -> assertEquals(1,
                        ((Number) SchemaParity.member(schema, "worktree_sha_version").get("const")).intValue(),
                        "the schema's hash version stays 1"),
                () -> assertEquals(1,
                        ((Number) SchemaParity.document(written()).get("worktree_sha_version")).intValue(),
                        "the record's written hash version stays 1"));
    }

    @Test
    @DisplayName("the comparison reports exactly the member the file has and the record lacks")
    void fileOnlyNegativeControl() {
        var diffs = SchemaParity.withFileOnly(SchemaParity.members(written()), SchemaParity.load(RESOURCE),
                "synthetic_member");

        assertEquals(List.of("file-only:synthetic_member"), diffs, "only the extra file member is reported");
    }

    @Test
    @DisplayName("the comparison reports exactly the member the record has and the file lacks")
    void recordOnlyNegativeControl() {
        var diffs = SchemaParity.withRecordOnly(SchemaParity.members(written()), SchemaParity.load(RESOURCE), "kind");

        assertEquals(List.of("record-only:kind"), diffs, "only the missing file member is reported");
    }
}
