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
import java.util.stream.Stream;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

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

    private static final Instant AT = Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    private static final String FILE_A = "pm-core/src/main/java/de/planmarshall/core/store/EpicIntent.java";
    private static final String FILE_B = "pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicAct.java";
    private static final String PARSED = "### Claim Labels\n\n- OBSERVED: the claim is stated";
    private static final String DESTINATION = Generators.letterStrings(20, 60).next();
    private static final String NON_GOAL = Generators.letterStrings(5, 30).next();
    private static final List<String> DONE_WHEN = List.of(Generators.letterStrings(10, 40).next(),
            Generators.letterStrings(10, 40).next(), Generators.letterStrings(10, 40).next());
    private static final String SOURCE_CLAIM_TEXT = Generators.letterStrings(10, 50).next();
    private static final String ROW_DONE_WHEN = Generators.letterStrings(10, 50).next();
    private static final String WORKSTREAM_TITLE = Generators.letterStrings(5, 30).next();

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
        var claims = Arrays.stream(landed).map(in -> new SourceClaim(SOURCE_CLAIM_TEXT, in, null)).toList();
        return new EpicIntent(DESTINATION, DONE_WHEN, List.of(NON_GOAL), List.of(), claims);
    }

    private Row row(String planId, String workstreamId, List<String> prerequisites, String specSection,
            String doneWhen, String path) {
        return Row.builder().planId(planId).replaces(null).workstreamId(workstreamId)
                .prerequisites(prerequisites)
                .declaredSurface(new DeclaredSurface(List.of(path), List.of()))
                .specSection(specSection).doneWhen(doneWhen).editedByOperator(false).build();
    }

    private DecompositionDraft draft(@Nullable EpicIntent intent, List<Row> rows, Map<String, String> sections,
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
        return draft(intent(planA, NON_GOAL),
                List.of(row(planA, "ws-one", List.of(), planA, ROW_DONE_WHEN, FILE_A)),
                Map.of(planA, PARSED), List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)));
    }

    private DecompositionChecks.Context context(DecompositionDraft draft, @Nullable EpicHeader header,
            EpicQueueRow... committed) {
        Objects.requireNonNull(draft, "draft");
        return new DecompositionChecks.Context(epicId, header, List.of(committed), view);
    }

    private EpicQueueRow committed(String planId, EpicQueueRow.Status status, String path) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(planId)
                .ordinal("PLAN-" + planId)
                .position(1)
                .workstreamId("ws-one")
                .status(status)
                .prerequisites(List.of())
                .declaredSurface(new DeclaredSurface(List.of(path), List.of()))
                .specSection(planId)
                .doneWhen(ROW_DONE_WHEN)
                .stagedAt(AT)
                .updatedAt(AT)
                .build();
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
        var draft = draft(intent(planA, NON_GOAL),
                List.of(row(planA, "ws-one", List.of(), planA, ROW_DONE_WHEN, FILE_A),
                        row(planB, "ws-one", List.of(), planB, ROW_DONE_WHEN, FILE_A)),
                Map.of(planA, PARSED, planB, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)));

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
        var draft = draft(intent(planA, NON_GOAL),
                List.of(row(planA, "ws-one", List.of(planB), planA, ROW_DONE_WHEN, FILE_A),
                        row(planB, "ws-one", List.of(planA), planB, ROW_DONE_WHEN, FILE_B)),
                Map.of(planA, PARSED, planB, PARSED),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)));

        var checks = DecompositionChecks.check(draft, context(draft, null));

        var finding = finding(checks, DecompositionChecks.PREREQUISITE_CYCLE);
        assertAll("the cycle finding",
                () -> assertNotNull(finding.planId(), "the finding names a row"),
                () -> assertFalse(checks.passes(), "the checks do not pass"));
    }

    @Test
    @DisplayName("a missing workstream fails with its row and cause")
    void missingWorkstreamFails() {
        var draft = draft(intent(planA, NON_GOAL),
                List.of(row(planA, "ws-missing", List.of(), planA, ROW_DONE_WHEN, FILE_A)),
                Map.of(planA, PARSED), List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)));

        var checks = DecompositionChecks.check(draft, context(draft, null));

        var finding = finding(checks, DecompositionChecks.MISSING_WORKSTREAM);
        assertAll("the workstream finding",
                () -> assertEquals(planA, finding.planId(), "the finding names the row"),
                () -> assertFalse(checks.passes(), "the checks do not pass"));
    }

    @ParameterizedTest(name = "{2}")
    @MethodSource("sectionStateCases")
    @DisplayName("each section parse state is its own finding with the row")
    void sectionStatesFail(@Nullable String section, String cause, String message) {
        var sections = section == null ? Map.<String, String>of() : Map.of(planA, section);
        var draft = draft(intent(planA, NON_GOAL),
                List.of(row(planA, "ws-one", List.of(), planA, ROW_DONE_WHEN, FILE_A)),
                sections, List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)));

        assertEquals(planA, finding(DecompositionChecks.check(draft, context(draft, null)), cause).planId(),
                message);
    }

    static Stream<Arguments> sectionStateCases() {
        var seven = "### Deliverables\n\n" + String.join("\n", IntStream.rangeClosed(1, 7)
                .mapToObj(index -> index + ". **The deliverable " + index + ".**").toList())
                + "\n\n" + PARSED;
        return Stream.of(
                Arguments.of("### Claim Labels\n\nprose where a list belongs", DecompositionChecks.CLAIM_SECTION_UNREADABLE,
                        "the unreadable finding names the row"),
                Arguments.of(null, DecompositionChecks.SECTION_ABSENT,
                        "the absent finding names the row"),
                Arguments.of("### Claim Labels\n\n   \n", DecompositionChecks.SECTION_EMPTY,
                        "the empty finding names the row"),
                Arguments.of(seven, DecompositionChecks.SECTION_TOO_LARGE,
                        "the too-large finding names the row"));
    }

    private enum PlacementKind {
        ORPHAN, ROW, NON_GOAL, DROPPED_WITHOUT_REASON, DROPPED_WITH_REASON
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(PlacementKind.class)
    @DisplayName("a source claim is placed only in a staged row, a non-goal, or dropped with a reason")
    void sourceClaimPlacement(PlacementKind kind) {
        var hasRow = kind != PlacementKind.ORPHAN;
        var landedIn = switch (kind) {
            case ORPHAN -> "plan-without-row";
            case ROW -> planA;
            case NON_GOAL -> NON_GOAL;
            case DROPPED_WITHOUT_REASON, DROPPED_WITH_REASON -> "dropped";
        };
        var reason = kind == PlacementKind.DROPPED_WITH_REASON ? "Carried by another epic" : null;
        var offered = kind == PlacementKind.ROW || kind == PlacementKind.NON_GOAL
                || kind == PlacementKind.DROPPED_WITH_REASON;
        var message = switch (kind) {
            case ORPHAN -> "an unplaced claim refuses agree";
            case ROW -> "a claim landed in a row is placed";
            case NON_GOAL -> "a claim landed in a non-goal is placed";
            case DROPPED_WITHOUT_REASON -> "a dropped claim without a reason is unplaced";
            case DROPPED_WITH_REASON -> "a dropped claim with a reason is placed";
        };
        var intent = new EpicIntent(DESTINATION, DONE_WHEN, List.of(NON_GOAL), List.of(),
                List.of(new SourceClaim(SOURCE_CLAIM_TEXT, landedIn, reason)));
        var rows = hasRow ? List.of(row(planA, "ws-one", List.of(), planA, ROW_DONE_WHEN, FILE_A)) : List.<Row>of();
        var sections = hasRow ? Map.of(planA, PARSED) : Map.<String, String>of();
        var draft = draft(intent, rows, sections, List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)));
        var checks = DecompositionChecks.check(draft, context(draft, null));

        if (offered) {
            assertTrue(checks.agreeOffered(), message);
            return;
        }
        assertAll("the unplaced claim",
                () -> assertFalse(checks.agreeOffered(), "the unplaced claim refuses agree"),
                () -> assertEquals(DecompositionChecks.UNPLACED_SOURCE_CLAIM,
                        finding(checks, DecompositionChecks.UNPLACED_SOURCE_CLAIM).cause(), message));
    }

    @Test
    @DisplayName("a dropped row leaves its source claim unplaced while a claim placed in a staged row stays placed")
    void droppedRowAndCommittedClaimPlacement() {
        var droppedRow = committed(planA, EpicQueueRow.Status.STAGED, FILE_A);
        var droppedDraft = draft(intent(planA, NON_GOAL),
                List.of(row(planB, "ws-one", List.of(), planB, ROW_DONE_WHEN, FILE_B)),
                Map.of(planB, PARSED), List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)));
        var droppedDraftWithOperatorDrop = DecompositionDraft.builder()
                .formatVersion(droppedDraft.formatVersion()).run(droppedDraft.run())
                .instruction(droppedDraft.instruction()).intent(droppedDraft.intent())
                .rows(droppedDraft.rows()).sections(droppedDraft.sections())
                .workstreams(droppedDraft.workstreams()).dropped(droppedDraft.dropped())
                .operatorDropped(List.of(planA)).updatedAt(AT).build();
        var placedDraft = draft(intent(planB, NON_GOAL),
                List.of(row(planB, "ws-one", List.of(), planB, ROW_DONE_WHEN, FILE_B)),
                Map.of(planB, PARSED), List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)));
        var committedClaim = draft(new EpicIntent(DESTINATION, DONE_WHEN, List.of(NON_GOAL), List.of(),
                        List.of(new SourceClaim(SOURCE_CLAIM_TEXT, planB, null))),
                List.of(row(planA, "ws-one", List.of(), planA, ROW_DONE_WHEN, FILE_A)),
                Map.of(planA, PARSED), List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)));
        var committedContext = new DecompositionChecks.Context(epicId, null,
                List.of(committed(planB, EpicQueueRow.Status.RUNNING, FILE_B)), view);

        var droppedChecks = DecompositionChecks.check(droppedDraftWithOperatorDrop,
                context(droppedDraftWithOperatorDrop, null, droppedRow));
        var placedChecks = DecompositionChecks.check(placedDraft,
                context(placedDraft, null, droppedRow));

        assertAll("the retained placements",
                () -> assertTrue(droppedChecks.ready(),
                        "the dropped-row draft has a staged row and is ready"),
                () -> assertEquals(DecompositionChecks.UNPLACED_SOURCE_CLAIM,
                        finding(droppedChecks, DecompositionChecks.UNPLACED_SOURCE_CLAIM).cause(),
                        "the claim naming the operator-dropped row is unplaced"),
                () -> assertEquals(planA,
                        finding(droppedChecks, DecompositionChecks.UNPLACED_SOURCE_CLAIM).planId(),
                        "the finding names the dropped row"),
                () -> assertFalse(droppedChecks.agreeOffered(),
                        "the unplaced claim refuses agree on a ready draft"),
                () -> assertTrue(placedChecks.ready(), "the placed-claim draft is ready"),
                () -> assertTrue(placedChecks.passes(), "the claim placed in the staged row passes"),
                () -> assertTrue(placedChecks.agreeOffered(), "agree is offered for a placed claim"),
                () -> assertTrue(DecompositionChecks.check(committedClaim, committedContext).agreeOffered(),
                        "a claim landed in a committed running row stays placed"));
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
        var written = store.write(draft, 0L);
        var broken = draft(intent("plan-without-row"), List.of(), Map.of(),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)));

        DecompositionChecks.check(broken, context(broken, null));

        assertEquals(Optional.of(written), store.read(), "the stored draft is untouched by the checks");
    }

    @Test
    @DisplayName("the ready condition and the closing submit follow the draft and the committed intent")
    void readyConditionAndClosingSubmit() {
        var valid = validDraft();
        var noIntent = draft(null, valid.rows(), valid.sections(), valid.workstreams());
        var noRows = draft(intent(planA, NON_GOAL), List.of(), valid.sections(), valid.workstreams());
        var unreadable = draft(intent(planA, NON_GOAL),
                List.of(row(planA, "ws-one", List.of(), planA, ROW_DONE_WHEN, FILE_A)),
                Map.of(planA, "### Claim Labels\n\nprose where a list belongs"),
                List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)));
        var committedIntent = header(intent(planA, NON_GOAL));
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
                () -> assertEquals(valid.revision() + 1, accepted.draft().revision(),
                        "the accepted closing submit raises the revision"),
                () -> assertEquals(valid.rows(), accepted.draft().rows(),
                        "the accepted closing submit keeps the draft's rows"));
    }
}
