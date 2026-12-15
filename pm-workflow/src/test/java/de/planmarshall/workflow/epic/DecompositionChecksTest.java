/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.DecompositionDraft.Row;
import de.planmarshall.core.store.DecompositionDraft.Run;
import de.planmarshall.core.store.DecompositionDraftStore;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.Workstream;
import de.planmarshall.core.store.EpicIntent;
import de.planmarshall.core.store.EpicIntent.SourceClaim;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.workflow.epic.DecompositionChecks.Finding;
import de.planmarshall.workflow.epic.DecompositionSubmits.Refused;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * {@link DecompositionChecks} checks a decomposition draft the way the ledger would: the surface disjointness, the
 * prerequisite acyclicity, a workstream for every plan, the claim-section parse state and the placement of every source
 * claim. A failing check is a finding with its row and cause and never discards the draft; the ready condition and the
 * closing submit follow the specification.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds its value under test in the assertion, by design
@DisplayName("Decomposition checks")
class DecompositionChecksTest {

    private static final Instant AT = Instant.parse("2026-12-15T10:00:00Z");
    private static final String FILE_A = "pm-core/src/main/java/de/planmarshall/core/store/EpicIntent.java";
    private static final String FILE_B = "pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicAct.java";
    private static final String PARSED = "### Claim Labels\n\n- OBSERVED: the claim is stated";

    @TempDir
    Path base;

    private String suffix;
    private String epicId;
    private String planA;
    private String planB;
    private WorkspaceView view;

    @BeforeEach
    void setUp() {
        suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        epicId = "epic-" + suffix;
        planA = "plan-a-" + suffix;
        planB = "plan-b-" + suffix;
        view = new WorkspaceView(Set.of(FILE_A, FILE_B), Map.of("pm-core", "pm-core", "pm-workflow", "pm-workflow"),
                Set.of(".marshall/local"));
    }

    private static EpicIntent intent(String... landed) {
        var claims = Arrays.stream(landed).map(in -> new SourceClaim("The source claim text", in,
                "dropped".equals(in) ? null : null)).toList();
        return new EpicIntent("The epic states where it ends clearly",
                List.of("The first check passes", "The second check passes", "The third check passes"),
                List.of("No chat integration"), List.of(), claims);
    }

    private Row row(String planId, String workstreamId, List<String> prerequisites, String specSection,
            String doneWhen, String path) {
        return Row.builder().planId(planId).replaces(null).workstreamId(workstreamId)
                .prerequisites(prerequisites)
                .declaredSurface(new DeclaredSurface(List.of(path), List.of()))
                .specSection(specSection).doneWhen(doneWhen).editedByOperator(false).build();
    }

    private DecompositionDraft draft(EpicIntent intent, List<Row> rows, Map<String, String> sections,
            List<Workstream> workstreams) {
        return DecompositionDraft.builder()
                .formatVersion(DecompositionDraft.FORMAT_VERSION)
                .run(Run.FIRST)
                .instruction(null)
                .intent(intent)
                .rows(rows)
                .sections(sections)
                .workstreams(workstreams)
                .dropped(List.of())
                .operatorDropped(List.of())
                .updatedAt(AT)
                .build();
    }

    private DecompositionDraft validDraft() {
        return draft(intent(planA, "No chat integration"),
                List.of(row(planA, "ws-one", List.of(), planA, "The row check passes clearly", FILE_A)),
                Map.of(planA, PARSED), List.of(new Workstream("ws-one", "The first workstream", 1)));
    }

    private DecompositionChecks.Context context(DecompositionDraft draft, EpicHeader header, EpicQueueRow... committed) {
        Objects.requireNonNull(draft, "draft");
        return new DecompositionChecks.Context(epicId, header, List.of(committed), view);
    }

    private EpicHeader header(EpicIntent intent) {
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(epicId)
                .title("Epic " + epicId)
                .createdAt(AT)
                .sources(List.of())
                .intent(intent)
                .workstreams(List.of())
                .parallelizationScope(4)
                .autoStart(true)
                .overlapMaxFiles(0)
                .lifecycle(EpicHeader.Lifecycle.DECOMPOSING)
                .terminalReason(null)
                .archivedAt(null)
                .completionReview(null)
                .build();
    }

    private static Finding finding(DecompositionChecks.Checks checks, String cause) {
        return checks.findings().stream().filter(finding -> finding.cause().equals(cause)).findFirst()
                .orElseThrow(() -> new AssertionError("no finding with cause " + cause + " in " + checks.findings()));
    }

    @Test
    @DisplayName("a valid draft passes every check, is ready and offers agree")
    void validDraftPasses() {
        var draft = validDraft();

        var checks = DecompositionChecks.check(draft, context(draft, null));

        assertAll("the valid draft",
                () -> assertTrue(checks.findings().isEmpty(), "a valid draft has no finding"),
                () -> assertTrue(checks.passes(), "every decomposition check passes"),
                () -> assertTrue(checks.ready(), "the draft is decomposition-ready"),
                () -> assertTrue(checks.agreeOffered(), "agree is offered while every check passes"));
    }

    @Test
    @DisplayName("a surface overlap fails alone with its row and cause")
    void surfaceOverlapFails() {
        var draft = draft(intent(planA, "No chat integration"),
                List.of(row(planA, "ws-one", List.of(), planA, "The row check passes clearly", FILE_A),
                        row(planB, "ws-one", List.of(), planB, "The second row check passes", FILE_A)),
                Map.of(planA, PARSED, planB, PARSED),
                List.of(new Workstream("ws-one", "The first workstream", 1)));

        var checks = DecompositionChecks.check(draft, context(draft, null));

        var finding = finding(checks, DecompositionChecks.SURFACE_OVERLAP);
        assertAll("the overlap finding",
                () -> assertEquals(planA, finding.planId(), "the finding names the row"),
                () -> assertFalse(checks.passes(), "the checks do not pass"),
                () -> assertFalse(checks.agreeOffered(), "agree is not offered"));
    }

    @Test
    @DisplayName("a prerequisite cycle fails with its row and cause")
    void prerequisiteCycleFails() {
        var draft = draft(intent(planA, "No chat integration"),
                List.of(row(planA, "ws-one", List.of(planB), planA, "The row check passes clearly", FILE_A),
                        row(planB, "ws-one", List.of(planA), planB, "The second row check passes", FILE_B)),
                Map.of(planA, PARSED, planB, PARSED),
                List.of(new Workstream("ws-one", "The first workstream", 1)));

        var checks = DecompositionChecks.check(draft, context(draft, null));

        var finding = finding(checks, DecompositionChecks.PREREQUISITE_CYCLE);
        assertAll("the cycle finding",
                () -> assertNotNull(finding.planId(), "the finding names a row"),
                () -> assertFalse(checks.passes(), "the checks do not pass"));
    }

    @Test
    @DisplayName("a missing workstream fails with its row and cause")
    void missingWorkstreamFails() {
        var draft = draft(intent(planA, "No chat integration"),
                List.of(row(planA, "ws-missing", List.of(), planA, "The row check passes clearly", FILE_A)),
                Map.of(planA, PARSED), List.of(new Workstream("ws-one", "The first workstream", 1)));

        var checks = DecompositionChecks.check(draft, context(draft, null));

        var finding = finding(checks, DecompositionChecks.MISSING_WORKSTREAM);
        assertAll("the workstream finding",
                () -> assertEquals(planA, finding.planId(), "the finding names the row"),
                () -> assertFalse(checks.passes(), "the checks do not pass"));
    }

    @Test
    @DisplayName("each section parse state is its own finding with the row")
    void sectionStatesFail() {
        var unreadable = draft(intent(planA, "No chat integration"),
                List.of(row(planA, "ws-one", List.of(), planA, "The row check passes clearly", FILE_A)),
                Map.of(planA, "### Claim Labels\n\nprose where a list belongs"),
                List.of(new Workstream("ws-one", "The first workstream", 1)));
        var absent = draft(intent(planA, "No chat integration"),
                List.of(row(planA, "ws-one", List.of(), planA, "The row check passes clearly", FILE_A)),
                Map.of(), List.of(new Workstream("ws-one", "The first workstream", 1)));
        var empty = draft(intent(planA, "No chat integration"),
                List.of(row(planA, "ws-one", List.of(), planA, "The row check passes clearly", FILE_A)),
                Map.of(planA, "### Claim Labels\n\n   \n"),
                List.of(new Workstream("ws-one", "The first workstream", 1)));
        var seven = "### Deliverables\n\n" + String.join("\n", IntStream.rangeClosed(1, 7)
                .mapToObj(index -> index + ". **The deliverable " + index + ".**").toList())
                + "\n\n" + PARSED;
        var tooLarge = draft(intent(planA, "No chat integration"),
                List.of(row(planA, "ws-one", List.of(), planA, "The row check passes clearly", FILE_A)),
                Map.of(planA, seven), List.of(new Workstream("ws-one", "The first workstream", 1)));

        assertAll("the section findings",
                () -> assertEquals(planA, finding(DecompositionChecks.check(unreadable,
                                context(unreadable, null)), DecompositionChecks.CLAIM_SECTION_UNREADABLE).planId(),
                        "the unreadable finding names the row"),
                () -> assertEquals(planA, finding(DecompositionChecks.check(absent,
                                context(absent, null)), DecompositionChecks.SECTION_ABSENT).planId(),
                        "the absent finding names the row"),
                () -> assertEquals(planA, finding(DecompositionChecks.check(empty,
                                context(empty, null)), DecompositionChecks.SECTION_EMPTY).planId(),
                        "the empty finding names the row"),
                () -> assertEquals(planA, finding(DecompositionChecks.check(tooLarge,
                                context(tooLarge, null)), DecompositionChecks.SECTION_TOO_LARGE).planId(),
                        "the too-large finding names the row"));
    }

    @Test
    @DisplayName("an unplaced source claim refuses agree and returns after the operator drops its row")
    void unplacedSourceClaimAndDrop() {
        var orphan = draft(intent("plan-without-row"), List.of(), Map.of(),
                List.of(new Workstream("ws-one", "The first workstream", 1)));
        var placedInRow = validDraft();
        var placedInNonGoal = draft(intent("No chat integration"),
                List.of(row(planA, "ws-one", List.of(), planA, "The row check passes clearly", FILE_A)),
                Map.of(planA, PARSED), List.of(new Workstream("ws-one", "The first workstream", 1)));
        var droppedWithoutReason = draft(intent("dropped"),
                List.of(row(planA, "ws-one", List.of(), planA, "The row check passes clearly", FILE_A)),
                Map.of(planA, PARSED), List.of(new Workstream("ws-one", "The first workstream", 1)));
        var droppedWithReason = draft(new EpicIntent("The epic states where it ends clearly",
                        List.of("The first check passes", "The second check passes", "The third check passes"),
                        List.of("No chat integration"), List.of(),
                        List.of(new SourceClaim("The source claim text", "dropped", "Carried by another epic"))),
                List.of(row(planA, "ws-one", List.of(), planA, "The row check passes clearly", FILE_A)),
                Map.of(planA, PARSED), List.of(new Workstream("ws-one", "The first workstream", 1)));

        assertAll("the source claim placement",
                () -> assertFalse(DecompositionChecks.check(orphan, context(orphan, null)).agreeOffered(),
                        "an unplaced claim refuses agree"),
                () -> assertEquals(DecompositionChecks.UNPLACED_SOURCE_CLAIM,
                        finding(DecompositionChecks.check(orphan, context(orphan, null)),
                                DecompositionChecks.UNPLACED_SOURCE_CLAIM).cause(),
                        "the finding names the unplaced source claim"),
                () -> assertTrue(DecompositionChecks.check(placedInRow,
                        context(placedInRow, null)).agreeOffered(), "a claim landed in a row is placed"),
                () -> assertTrue(DecompositionChecks.check(placedInNonGoal,
                        context(placedInNonGoal, null)).agreeOffered(), "a claim landed in a non-goal is placed"),
                () -> assertEquals(DecompositionChecks.UNPLACED_SOURCE_CLAIM,
                        finding(DecompositionChecks.check(droppedWithoutReason,
                                context(droppedWithoutReason, null)), DecompositionChecks.UNPLACED_SOURCE_CLAIM).cause(),
                        "a dropped claim without a reason is unplaced"),
                () -> assertTrue(DecompositionChecks.check(droppedWithReason,
                        context(droppedWithReason, null)).agreeOffered(), "a dropped claim with a reason is placed"));

        var droppedDraft = DecompositionDraft.builder()
                .formatVersion(placedInRow.formatVersion()).run(placedInRow.run())
                .instruction(placedInRow.instruction()).intent(placedInRow.intent())
                .rows(List.of()).sections(placedInRow.sections()).workstreams(placedInRow.workstreams())
                .dropped(List.of()).operatorDropped(List.of(planA)).updatedAt(AT).build();
        assertFalse(DecompositionChecks.check(droppedDraft, context(droppedDraft, null)).agreeOffered(),
                "dropping the named row returns its claim to be placed");
    }

    @Test
    @DisplayName("a failing check never discards the draft")
    void failingCheckKeepsDraft() throws Exception {
        var draft = validDraft();
        var scope = JournalScope.epic(base, "project-" + suffix, epicId);
        Files.createDirectories(scope.pathBase());
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        AuditSink auditSink = createNiceMock(AuditSink.class);
        replay(auditSink);
        var store = new DecompositionDraftStore(scope, locks, auditSink,
                Clock.fixed(AT, ZoneOffset.UTC));
        store.write(draft);
        var broken = draft(intent("plan-without-row"), List.of(), Map.of(),
                List.of(new Workstream("ws-one", "The first workstream", 1)));

        DecompositionChecks.check(broken, context(broken, null));

        assertEquals(Optional.of(draft), store.read(), "the stored draft is untouched by the checks");
    }

    @Test
    @DisplayName("the ready condition and the closing submit follow the draft and the committed intent")
    void readyConditionAndClosingSubmit() {
        var valid = validDraft();
        var noIntent = draft(null, valid.rows(), valid.sections(), valid.workstreams());
        var noRows = draft(intent(planA, "No chat integration"), List.of(), valid.sections(), valid.workstreams());
        var unreadable = draft(intent(planA, "No chat integration"),
                List.of(row(planA, "ws-one", List.of(), planA, "The row check passes clearly", FILE_A)),
                Map.of(planA, "### Claim Labels\n\nprose where a list belongs"),
                List.of(new Workstream("ws-one", "The first workstream", 1)));
        var committedIntent = header(intent(planA, "No chat integration"));
        var noIntentInDraftWithHeader = draft(null, valid.rows(), valid.sections(), valid.workstreams());

        assertAll("the ready condition",
                () -> assertFalse(DecompositionChecks.check(noIntent, context(noIntent, null)).ready(),
                        "a draft without an intent is not ready"),
                () -> assertFalse(DecompositionChecks.check(noRows, context(noRows, null)).ready(),
                        "a draft without a staged row is not ready"),
                () -> assertFalse(DecompositionChecks.check(unreadable, context(unreadable, null)).ready(),
                        "a draft with an unparsed section is not ready"),
                () -> assertTrue(DecompositionChecks.check(noIntentInDraftWithHeader,
                                context(noIntentInDraftWithHeader, committedIntent)).ready(),
                        "the committed epic's intent makes the draft ready"));
        var refused = assertInstanceOf(Refused.class,
                DecompositionSubmits.decompose(noIntent, null, AT), "the closing submit is refused");
        var accepted = assertInstanceOf(DecompositionSubmits.Accepted.class,
                DecompositionSubmits.decompose(valid, null, AT), "the ready closing submit is accepted");
        assertAll("the closing submit",
                () -> assertEquals(DecompositionSubmits.INVALID_LINK_ARGS, refused.code(),
                        "the refusal is invalid_link_args"),
                () -> assertEquals(DecompositionSubmits.DECOMPOSITION_NOT_READY, refused.reason(),
                        "the detail is decomposition_not_ready"),
                () -> assertEquals(valid, accepted.draft(), "the accepted closing submit keeps the draft"));
    }
}
