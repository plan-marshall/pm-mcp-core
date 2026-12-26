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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The {@code commit} row of the change ledger (Store Schemas § Change Ledger Record): it carries the commit, the paths
 * it carried and the digest of the tree it was made on, taken before the commit: the build row's digest when the tree is
 * the one that build ran on, and otherwise a digest no build row need carry. The
 * {@code git.pre-commit-verify-freshness} verb is specified to read no {@code commit} row; the row names the tree the
 * commit was made on. The digest shapes are the wire contract; the paths are generated.
 */
@EnableGeneratorController
@DisplayName("Change ledger commit row")
@SuppressWarnings("java:S5778") // the lambdas name the refused row; hoisting its arguments hides the case
class ChangeLedgerCommitRowTest {

    private static final String SCHEMA = "de/planmarshall/core/store/change-ledger-record.schema.json";
    private static final String TREE = "a".repeat(64);
    private static final String COMMIT = "b".repeat(40);
    private static final Instant RECORDED_AT = Instant.parse("2026-11-23T10:00:00Z");

    private static String path() {
        return CoreGenerators.lowerCaseWords(1, 12).next() + ".txt";
    }

    /** A commit row with no commit, the refusal the kind carries; one builder call for an `assertThrows` lambda. */
    private static ChangeLedgerRecord commitRowWithoutSha(String path) {
        return ChangeLedgerRecord.builder().kind(Kind.COMMIT).worktreeSha(TREE)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).changedPaths(List.of(path))
                .recordedAt(RECORDED_AT).build();
    }

    @Test
    @DisplayName("a commit row round-trips with its commit, paths and origin")
    void commitRowRoundTrips() {
        var row = ChangeLedgerRecord.builder().kind(Kind.COMMIT).worktreeSha(TREE)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).commitSha(COMMIT)
                .changedPaths(List.of(path(), path())).changeOrigin(ChangeOrigin.PLAN_CHANGE)
                .recordedAt(RECORDED_AT).build();

        var read = ChangeLedgerCodec.read(Path.of("change-ledger.jsonl"), ChangeLedgerCodec.write(row));

        assertAll(
                () -> assertEquals(Kind.COMMIT, read.kind(), "the commit kind should round-trip"),
                () -> assertEquals(row, read, "the commit row should round-trip unchanged"));
    }

    private static RemediationRound remediation() {
        return new RemediationRound(Generators.enumValues(RemediationClass.class).next(),
                Generators.integers(1, 9).next());
    }

    /** A row with the given kind, origin and remediation; one builder call for an `assertThrows` lambda. */
    private static ChangeLedgerRecord row(Kind kind, ChangeOrigin origin, RemediationRound remediation) {
        return ChangeLedgerRecord.builder().kind(kind).worktreeSha(TREE)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).commitSha(COMMIT)
                .changedPaths(List.of(path())).changeOrigin(origin).remediation(remediation).recordedAt(RECORDED_AT)
                .build();
    }

    @Test
    @DisplayName("the commit row of a remediation fix round-trips with its class and round (wire names)")
    void fixCommitRowRoundTrips() {
        var remediation = remediation();
        var row = row(Kind.COMMIT, ChangeOrigin.REMEDIATION_FIX, remediation);

        var document = ChangeLedgerCodec.write(row);
        var read = ChangeLedgerCodec.read(Path.of("change-ledger.jsonl"), document);

        assertAll("the commit row of a fix",
                () -> assertEquals(row, read, "the fix commit row round-trips unchanged"),
                () -> assertTrue(new String(document, StandardCharsets.UTF_8).contains(
                                "\"change_origin\":\"remediation_fix\",\"remediation\":{\"remediation_class\":\"%s\",\"round\":%d}"
                                        .formatted(remediation.remediationClass().wireName(), remediation.round())),
                        "the row names its class and round on the wire"),
                () -> assertEquals(List.of(), SchemaValidation.validate(
                                SchemaValidation.compile(SchemaResource.text(SCHEMA)),
                                new String(document, StandardCharsets.UTF_8)),
                        "the written fix commit row passes the schema"));
    }

    @Test
    @DisplayName("a remediation stands exactly beside the origin remediation_fix, on a commit row alone")
    void remediationFollowsTheOrigin() {
        var remediation = remediation();

        assertAll("the refused combinations",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> row(Kind.COMMIT, ChangeOrigin.PLAN_CHANGE, remediation),
                        "a plan change names no remediation round"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> row(Kind.COMMIT, ChangeOrigin.QUALITY_GATE_AUTOFIX, remediation),
                        "an auto-fix names no remediation round"),
                () -> assertThrows(IllegalArgumentException.class, () -> row(Kind.COMMIT, null, remediation),
                        "a row without an origin names no round"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> row(Kind.COMMIT, ChangeOrigin.REMEDIATION_FIX, null),
                        "a remediation fix names its class and round"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> row(Kind.CHANGE, ChangeOrigin.REMEDIATION_FIX, remediation),
                        "a change row is no fix commit"));
    }

    @ParameterizedTest(name = "{0}")
    // the malformed members are the wire contract: an unknown class, a round below 1, a missing and a foreign member
    @ValueSource(strings = {"{\"remediation_class\":\"cosmetics\",\"round\":1}",
            "{\"remediation_class\":\"analysis\",\"round\":0}", "{\"remediation_class\":\"analysis\"}", "{\"round\":1}",
            "{\"remediation_class\":\"analysis\",\"round\":1,\"commit_sha\":null}", "null"})
    @DisplayName("a malformed remediation member is refused by the codec")
    void malformedRemediationIsRefused(String member) {
        var row = row(Kind.COMMIT, ChangeOrigin.REMEDIATION_FIX, new RemediationRound(RemediationClass.ANALYSIS, 1));
        var document = new String(ChangeLedgerCodec.write(row), StandardCharsets.UTF_8)
                .replace("{\"remediation_class\":\"analysis\",\"round\":1}", member).getBytes(StandardCharsets.UTF_8);
        var file = Path.of("change-ledger.jsonl");

        assertThrows(StoreRefusal.class, () -> ChangeLedgerCodec.read(file, document),
                "a malformed remediation is unreadable");
    }

    @Test
    @DisplayName("a commit row without its commit sha is refused")
    void commitRowNeedsCommitSha() {
        var changedPath = path();

        var refused = assertThrows(IllegalArgumentException.class,
                () -> commitRowWithoutSha(changedPath), "a commit row without a commit sha is refused");

        assertTrue(refused.getMessage().contains("commit_sha"), "the refusal should name the commit sha");
    }

    @Test
    @DisplayName("a build row may omit the commit sha")
    void buildRowMayOmitCommitSha() {
        var row = ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(TREE)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).recordedAt(RECORDED_AT).build();

        assertNull(row.commitSha(), "a build row carries no commit sha");
    }

    @Test
    @DisplayName("the commit kind names itself commit on the wire")
    void commitKindWireName() {
        assertAll(
                () -> assertEquals("commit", Kind.COMMIT.wireName(), "the commit kind writes commit"),
                () -> assertEquals(Optional.of(Kind.COMMIT), Kind.fromWireName("commit"),
                        "the wire name reads back to the kind"));
    }
}
