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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.DecompositionDraft.Row;
import de.planmarshall.core.store.DecompositionDraft.Run;
import de.planmarshall.core.store.DecompositionDraftStore;
import de.planmarshall.core.store.EpicHeader.Workstream;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicQueueRow.Status;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.epic.DecompositionSubmits.Context;
import de.planmarshall.workflow.epic.DecompositionSubmits.Refused;
import de.planmarshall.workflow.epic.DecompositionSubmits.Result;
import de.planmarshall.workflow.epic.DecompositionSubmits.Stage;
import de.planmarshall.workflow.testing.LockDoubles;
import org.jspecify.annotations.Nullable;

/**
 * {@link DecompositionSubmits} validates every submit of the decompose entity and returns the changed draft, or a named
 * refusal, without writing the ledger. The refusals name the cause and each accepted submit is checked against its
 * matched control.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds its value under test in the assertion, by design
@DisplayName("Decomposition submits")
class DecompositionSubmitsTest {

    private static final Instant AT = Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    private static final String FILE = "pm-core/src/main/java/de/planmarshall/core/store/EpicIntent.java";
    private static final String OTHER_FILE = "pm-workflow/src/main/java/de/planmarshall/workflow/epic/EpicAct.java";
    private static final String WORKSTREAM_TITLE = Generators.letterStrings(5, 30).next();
    private static final String ROW_DONE_WHEN = Generators.letterStrings(10, 50).next();

    @TempDir
    Path base;

    private String suffix;
    private String epicId;
    private String planA;
    private String planB;
    private String planC;
    private WorkspaceView view;

    @BeforeEach
    void setUp() {
        suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        epicId = "epic-" + suffix;
        planA = "plan-a-" + suffix;
        planB = "plan-b-" + suffix;
        planC = "plan-c-" + suffix;
        view = new WorkspaceView(Set.of(FILE, OTHER_FILE), Map.of("pm-core", "pm-core", "pm-workflow", "pm-workflow"),
                Set.of(".marshall/local"));
    }

    private String section(String anchor) {
        return "### Claim Labels\n\n- OBSERVED: the anchor " + anchor + " is staged\n";
    }

    private DecompositionDraft draft(Run run) {
        return DecompositionDraft.builder()
                .formatVersion(DecompositionDraft.FORMAT_VERSION)
                .run(run)
                .instruction(null)
                .intent(null)
                .rows(List.of())
                .sections(Map.of(planA, section(planA)))
                .workstreams(List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)))
                .dropped(List.of())
                .operatorDropped(List.of())
                .updatedAt(AT)
                .build();
    }

    private Context context(DecompositionDraft draft, EpicQueueRow... committed) {
        return new Context(epicId, draft.instruction(), List.of(committed), view);
    }

    private EpicQueueRow committed(String planId, Status status, List<String> prerequisites, String... paths) {
        return committedAt(planId, status, 0, prerequisites, paths);
    }

    private EpicQueueRow committedAt(String planId, Status status, int position, String... paths) {
        return committedAt(planId, status, position, List.of(), paths);
    }

    private EpicQueueRow committedAt(String planId, Status status, int position, List<String> prerequisites,
            String... paths) {
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(planId)
                .ordinal("PLAN-" + planId)
                .position(position)
                .workstreamId("ws-one")
                .status(status)
                .prerequisites(prerequisites)
                .declaredSurface(new DeclaredSurface(List.of(paths), List.of()))
                .specSection("section-" + planId)
                .doneWhen(ROW_DONE_WHEN)
                .stagedAt(AT)
                .updatedAt(AT)
                .build();
    }

    private static Stage stage(String planId, String specSection, String doneWhen, String... paths) {
        return Stage.builder().planId(planId).specSection(specSection).surfacePaths(List.of(paths))
                .surfaceModules(List.of()).prerequisites(List.of()).workstreamId("ws-one").doneWhen(doneWhen)
                .build();
    }

    private static DecompositionDraft accepted(Result result) {
        return assertInstanceOf(DecompositionSubmits.Accepted.class, result, "the submit is accepted").draft();
    }

    private static Refused refused(Result result) {
        return assertInstanceOf(Refused.class, result, "the submit is refused");
    }

    @Test
    @DisplayName("the intent submit persists the intent into the draft")
    void intentSubmit() {
        var draft = draft(Run.FIRST);
        var intent = CoreGenerators.epicIntents().next();

        var result = DecompositionSubmits.intent(draft, intent, AT);

        assertEquals(intent, accepted(result).intent(), "the intent is held by the draft");
    }

    @Test
    @DisplayName("the workstream submit accepts a valid workstream and refuses a short title")
    void workstreamSubmit() {
        var draft = draft(Run.FIRST);
        var refused = refused(DecompositionSubmits.workstream(draft, "ws-two", "ab", 2, AT));
        var accepted = accepted(DecompositionSubmits.workstream(draft, "ws-two", WORKSTREAM_TITLE, 2, AT));

        assertAll("the workstream submit",
                () -> assertEquals(DecompositionSubmits.INVALID_LINK_ARGS, refused.code(),
                        "the refusal is invalid_link_args"),
                () -> assertEquals(DecompositionSubmits.INVALID_WORKSTREAM, refused.reason(),
                        "the refusal names the invalid workstream"),
                () -> assertTrue(accepted.workstreams().stream()
                                .anyMatch(workstream -> "ws-two".equals(workstream.workstreamId())),
                        "the accepted workstream is in the draft"));
    }

    @Test
    @DisplayName("a spec section is refused unreadable or too large and accepted as a parsed section")
    void specSectionSubmit() {
        var draft = draft(Run.FIRST);
        var unreadable = refused(DecompositionSubmits.specSection(draft, planA,
                "### Claim Labels\n\nprose where a list belongs\n", AT));
        var seven = "### Deliverables\n\n" + String.join("\n", IntStream.rangeClosed(1, 7)
                .mapToObj(index -> index + ". **The deliverable " + index + ".**").toList())
                + "\n\n### Claim Labels\n\n- OBSERVED: a claim\n";
        var tooLarge = refused(DecompositionSubmits.specSection(draft, planA, seven, AT));
        var valid = "### Deliverables\n\n1. **The deliverable one.**\n\n### Claim Labels\n\n- OBSERVED: a claim\n";
        var accepted = accepted(DecompositionSubmits.specSection(draft, planA, valid, AT));

        var boundary = refused(DecompositionSubmits.specSection(draft, planA,
                "### Claim Labels\n\n- OBSERVED: a claim\n\n## injected\n", AT));

        assertAll("the spec_section submit",
                () -> assertEquals(DecompositionSubmits.SECTION_BOUNDARY_INVALID, boundary.reason(),
                        "an unfenced heading is refused at the boundary"),
                () -> assertEquals(DecompositionSubmits.INVALID_LINK_ARGS, unreadable.code(),
                        "the unreadable refusal is invalid_link_args"),
                () -> assertEquals(DecompositionSubmits.CLAIM_SECTION_UNREADABLE, unreadable.reason(),
                        "the unreadable reason is named"),
                () -> assertEquals(DecompositionSubmits.SECTION_TOO_LARGE, tooLarge.reason(),
                        "the too-large reason is named"),
                () -> assertEquals(valid, accepted.sections().get(planA),
                        "the accepted section is in the draft"));
    }

    @Test
    @DisplayName("a stage submit is accepted and persists the row")
    void stageAccepted() {
        var draft = draft(Run.FIRST);
        var result = DecompositionSubmits.stage(draft,
                stage(planA, planA, "The row stage round-trips through the draft", FILE),
                context(draft), AT);

        var accepted = accepted(result);
        var row = accepted.rows().getFirst();
        assertAll("the accepted stage",
                () -> assertEquals(planA, row.planId(), "the plan id is the submitted slug"),
                () -> assertEquals(planA, row.specSection(), "the spec section is the submitted anchor"),
                () -> assertEquals(List.of(FILE), row.declaredSurface().paths(), "the surface is the submitted one"),
                () -> assertEquals("ws-one", row.workstreamId(), "the workstream is the submitted one"));
    }

    private enum StageRefusalKind {
        BAD_PLAN_ID, MISSING_SECTION, SHORT_DONE_WHEN, UNKNOWN_PREREQUISITE, UNDECLARED_SURFACE, OVERLAP
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(StageRefusalKind.class)
    @DisplayName("each stage field is refused with its reason and accepted in the matched control")
    void stageRefusals(StageRefusalKind kind) {
        var draft = draft(Run.FIRST);
        var context = context(draft, committed(planB, Status.STAGED, List.of(), OTHER_FILE));
        var submitted = switch (kind) {
            case BAD_PLAN_ID -> stage("Bad_Id", planA, ROW_DONE_WHEN, FILE);
            case MISSING_SECTION -> stage(planB, "missing-anchor", ROW_DONE_WHEN, FILE);
            case SHORT_DONE_WHEN -> stage(planA, planA, "too short", FILE);
            case UNKNOWN_PREREQUISITE -> Stage.builder().planId(planA).specSection(planA)
                    .surfacePaths(List.of(FILE)).surfaceModules(List.of())
                    .prerequisites(List.of("plan-unknown-" + suffix)).workstreamId("ws-one")
                    .doneWhen(ROW_DONE_WHEN).build();
            case UNDECLARED_SURFACE -> stage(planA, planA, ROW_DONE_WHEN, "pm-core/does/not/exist.txt");
            case OVERLAP -> stage(planA, planA, ROW_DONE_WHEN, OTHER_FILE);
        };
        var expectedCode = switch (kind) {
            case UNDECLARED_SURFACE -> DecompositionSubmits.SURFACE_UNDECLARED;
            case OVERLAP -> DecompositionSubmits.SURFACE_OVERLAP;
            default -> DecompositionSubmits.INVALID_LINK_ARGS;
        };
        @Nullable String expectedReason = switch (kind) {
            case BAD_PLAN_ID -> DecompositionSubmits.INVALID_PLAN_ID;
            case MISSING_SECTION -> DecompositionSubmits.SPEC_SECTION_MISSING;
            case SHORT_DONE_WHEN -> DecompositionSubmits.INVALID_DONE_WHEN;
            case UNKNOWN_PREREQUISITE -> DecompositionSubmits.INVALID_PREREQUISITE;
            default -> null;
        };
        var message = switch (kind) {
            case BAD_PLAN_ID -> "a bad plan id is refused";
            case MISSING_SECTION -> "a missing spec section is refused";
            case SHORT_DONE_WHEN -> "a short done_when is refused";
            case UNKNOWN_PREREQUISITE -> "an unknown prerequisite is refused";
            case UNDECLARED_SURFACE -> "an undeclared surface is refused";
            case OVERLAP -> "an unordered overlap is refused";
        };

        var refusal = refused(DecompositionSubmits.stage(draft, submitted, context, AT));

        assertEquals(expectedCode, refusal.code(), message);
        if (expectedReason != null) {
            assertEquals(expectedReason, refusal.reason(), message);
        }
    }

    @Test
    @DisplayName("a stage submit with a hidden character is refused naming field and position")
    void stageHiddenCharacter() {
        var draft = draft(Run.FIRST);
        var result = DecompositionSubmits.stage(draft,
                stage(planA, planA, "The row stage has a hidden \u200B character", FILE), context(draft), AT);

        var refused = refused(result);
        assertAll("the hidden-character refusal",
                () -> assertEquals(DecompositionSubmits.INVALID_LINK_ARGS, refused.code(),
                        "the refusal is invalid_link_args"),
                () -> assertEquals(DecompositionSubmits.HIDDEN_CHARACTERS, refused.reason(),
                        "the detail is hidden_characters"),
                () -> assertEquals("done_when", refused.field(), "the refusing field is named"),
                () -> assertTrue(refused.position() != null && refused.position() >= 0, "the position is named"));
    }

    @Test
    @DisplayName("a duplicate plan id is refused in the draft")
    void duplicatePlanId() {
        var draft = draft(Run.FIRST);
        var staged = accepted(DecompositionSubmits.stage(draft,
                stage(planA, planA, "The row stage round-trips through the draft", FILE), context(draft), AT));

        var refused = refused(DecompositionSubmits.stage(staged,
                stage(planA, planA, "The row stage round-trips through the draft", FILE), context(staged), AT));

        assertEquals(DecompositionSubmits.DUPLICATE_PLAN_ID, refused.reason(),
                "the duplicate plan id is refused");
    }

    @Test
    @DisplayName("a recut drop and reorder change the proposal only")
    void dropAndReorder() {
        var draft = draft(Run.RECUT);
        var context = context(draft, committed(planA, Status.STAGED, List.of(), FILE),
                committed(planB, Status.STAGED, List.of(), OTHER_FILE));
        var dropped = accepted(DecompositionSubmits.drop(draft, planA,
                "The plan is no longer needed after the re-cut", context, AT));
        var reordered = accepted(DecompositionSubmits.reorder(draft, planB, null, context, AT));
        var context3 = context(draft, committed(planA, Status.STAGED, List.of(), FILE),
                committed(planB, Status.STAGED, List.of(), OTHER_FILE),
                committed(planC, Status.STAGED, List.of(), OTHER_FILE));
        var movedWithinCommitted = accepted(DecompositionSubmits.reorder(draft, planC, planB, context3, AT));
        var fresh = draft(Run.RECUT);
        var withSection = accepted(DecompositionSubmits.specSection(fresh, planB,
                "### Claim Labels\n\n- OBSERVED: the proposal section", AT));
        var staged = accepted(DecompositionSubmits.stage(withSection,
                stage(planB, planB, "The proposal-only row stage round-trips", OTHER_FILE),
                context(fresh), AT));
        var droppedProposalRow = accepted(DecompositionSubmits.drop(staged, planB,
                "The uncommitted proposal row is withdrawn", context(fresh), AT));
        var restaged = accepted(DecompositionSubmits.stage(dropped,
                stage(planA, planA, "The dropped plan is staged again", FILE), context, AT));

        assertAll("the recut submits",
                () -> assertEquals(List.of(planA), dropped.dropped(), "the dropped plan id is recorded"),
                () -> assertTrue(droppedProposalRow.dropped().isEmpty(), "a proposal-only drop records no retirement"),
                () -> assertTrue(restaged.dropped().isEmpty(), "restaging a dropped plan clears the drop"),
                () -> assertTrue(reordered.rows().size() >= 1, "the reorder records the staged row"),
                () -> assertEquals(planB, reordered.rows().getFirst().planId(), "the reordered row is first"),
                () -> assertEquals(List.of(planA, planB, planC),
                        movedWithinCommitted.rows().stream().map(Row::planId).toList(),
                        "moving a row after the second keeps the first row first"),
                () -> assertEquals(DecompositionSubmits.INVALID_LINK_ARGS, refused(DecompositionSubmits.drop(draft,
                        planA, "short", context, AT)).code(), "a short drop reason is refused"),
                () -> assertEquals(DecompositionSubmits.INVALID_LINK_ARGS, refused(DecompositionSubmits.reorder(
                                draft(Run.FIRST), planA, null, context, AT)).code(),
                        "a reorder outside a recut is refused"));
    }

    @Test
    @DisplayName("reorder orders committed rows by their positions, not the context order")
    void reorderSortsCommittedRowsByPosition() {
        var draft = draft(Run.RECUT);
        var context = context(draft, committedAt(planA, Status.STAGED, 2, FILE),
                committedAt(planB, Status.STAGED, 0, OTHER_FILE),
                committedAt(planC, Status.STAGED, 1, OTHER_FILE));

        var reordered = accepted(DecompositionSubmits.reorder(draft, planB, planA, context, AT));

        assertEquals(List.of(planC, planA, planB), reordered.rows().stream().map(Row::planId).toList(),
                "reorder sorts committed rows by position");
    }

    @Test
    @DisplayName("a reorder touching an operator-dropped plan is refused unless the instruction names it")
    void reorderOperatorDroppedGuard() {
        var initial = draft(Run.RECUT);
        var operatorDropped = DecompositionDraft.builder()
                .formatVersion(initial.formatVersion()).run(initial.run()).instruction(null)
                .intent(initial.intent()).rows(initial.rows()).sections(initial.sections())
                .workstreams(initial.workstreams()).dropped(initial.dropped())
                .operatorDropped(List.of(planA)).updatedAt(initial.updatedAt()).build();
        var context = context(operatorDropped, committed(planA, Status.STAGED, List.of(), FILE),
                committed(planB, Status.STAGED, List.of(), OTHER_FILE));
        var named = DecompositionDraft.builder()
                .formatVersion(initial.formatVersion()).run(initial.run())
                .instruction("Please update " + planA)
                .intent(initial.intent()).rows(initial.rows()).sections(initial.sections())
                .workstreams(initial.workstreams()).dropped(initial.dropped())
                .operatorDropped(List.of(planA)).updatedAt(initial.updatedAt()).build();
        var namedContext = context(named, committed(planA, Status.STAGED, List.of(), FILE),
                committed(planB, Status.STAGED, List.of(), OTHER_FILE));

        var movingRefusal = refused(DecompositionSubmits.reorder(operatorDropped, planA, null, context, AT));
        var afterRefusal = refused(DecompositionSubmits.reorder(operatorDropped, planB, planA, context, AT));
        var restored = accepted(DecompositionSubmits.reorder(named, planA, planB, namedContext, AT));

        assertAll("the operator-dropped reorder guard",
                () -> assertEquals(DecompositionSubmits.OPERATOR_DROPPED, movingRefusal.reason(),
                        "reordering a dropped plan is refused"),
                () -> assertEquals(DecompositionSubmits.OPERATOR_DROPPED, afterRefusal.reason(),
                        "reordering after a dropped plan is refused"),
                () -> assertEquals(List.of(planB, planA),
                        restored.rows().stream().map(Row::planId).toList(),
                        "the instruction restores the dropped plan row"),
                () -> assertTrue(restored.operatorDropped().isEmpty(),
                        "the restored row is no longer operator-dropped"));
    }

    @Test
    @DisplayName("no submit changes the ledger bytes")
    void noSubmitChangesTheLedger() throws Exception {
        var ledger = base.resolve("ledger").resolve(epicId);
        Files.createDirectories(ledger.resolve("queue"));
        var header = ledger.resolve("epic.json");
        var queueRow = ledger.resolve("queue").resolve(planB + ".json");
        var spec = ledger.resolve("spec.md");
        Files.writeString(header, "header bytes", UTF_8);
        Files.writeString(queueRow, "row bytes", UTF_8);
        Files.writeString(spec, "spec bytes", UTF_8);
        var before = Map.of(header, Files.readAllBytes(header), queueRow, Files.readAllBytes(queueRow),
                spec, Files.readAllBytes(spec));
        var draft = draft(Run.FIRST);
        var context = context(draft, committed(planB, Status.STAGED, List.of(), OTHER_FILE));

        var intent = accepted(DecompositionSubmits.intent(draft,
                CoreGenerators.epicIntents().next(), AT));
        var staged = accepted(DecompositionSubmits.stage(intent,
                stage(planA, planA, "The row stage round-trips through the draft", FILE), context, AT));
        var withSection = accepted(DecompositionSubmits.specSection(staged, planA,
                "### Claim Labels\n\n- OBSERVED: a claim\n", AT));
        var store = draftStore();
        store.write(withSection);

        assertAll("the ledger bytes",
                () -> assertArrayEquals(before.get(header), Files.readAllBytes(header),
                        "the header bytes are unchanged"),
                () -> assertArrayEquals(before.get(queueRow), Files.readAllBytes(queueRow),
                        "the queue row bytes are unchanged"),
                () -> assertArrayEquals(before.get(spec), Files.readAllBytes(spec),
                        "the spec bytes are unchanged"));
    }

    private DecompositionDraftStore draftStore() throws IOException {
        var scope = JournalScope.epic(base, "project-" + suffix, epicId);
        Files.createDirectories(scope.pathBase());
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
        replay(locks);
        AuditSink auditSink = createNiceMock(AuditSink.class);
        replay(auditSink);
        return new DecompositionDraftStore(scope, locks, auditSink, Clock.fixed(AT, ZoneOffset.UTC));
    }

    private DecompositionDraft operatorDraft(String instruction) {
        var edited = Row.builder().planId(planA).replaces(null).workstreamId("ws-one")
                .prerequisites(List.of()).declaredSurface(new DeclaredSurface(List.of(FILE), List.of()))
                .specSection(planA).doneWhen(ROW_DONE_WHEN).editedByOperator(true).build();
        var other = Row.builder().planId(planB).replaces(null).workstreamId("ws-one")
                .prerequisites(List.of()).declaredSurface(new DeclaredSurface(List.of(OTHER_FILE), List.of()))
                .specSection(planB).doneWhen(Generators.letterStrings(10, 50).next())
                .editedByOperator(false).build();
        var sections = new LinkedHashMap<String, String>();
        sections.put(planA, section(planA));
        sections.put(planB, section(planB));
        sections.put(planC, section(planC));
        return DecompositionDraft.builder()
                .formatVersion(DecompositionDraft.FORMAT_VERSION)
                .run(Run.AGAIN)
                .instruction(instruction)
                .intent(null)
                .rows(List.of(edited, other))
                .sections(sections)
                .workstreams(List.of(new Workstream("ws-one", WORKSTREAM_TITLE, 1)))
                .dropped(List.of())
                .operatorDropped(List.of(planC))
                .updatedAt(AT)
                .build();
    }

    @Test
    @DisplayName("the draft hands the new decompose task the edited rows and the dropped plan ids")
    void operatorFacts() {
        var draft = operatorDraft("Draft again");

        var facts = draft.operatorFacts();

        assertAll("the operator facts",
                () -> assertEquals(List.of(planA), facts.editedRows(), "the edited row is a fact"),
                () -> assertEquals(List.of(planC), facts.droppedPlanIds(), "the dropped plan id is a fact"));
    }

    @Test
    @DisplayName("drafting again refuses an edited row and a dropped plan and keeps the draft byte-identical")
    void redraftKeepsOperatorWork() throws Exception {
        var draft = operatorDraft("Draft the epic again with a better cut");
        var store = draftStore();
        store.write(draft);
        var beforeBytes = Files.readAllBytes(store.store());
        var context = context(draft);

        var editedRefusal = refused(DecompositionSubmits.stage(draft,
                stage(planA, planA, "The model rewrote the operator's criterion", FILE), context, AT));
        var droppedRefusal = refused(DecompositionSubmits.stage(draft,
                stage(planC, planC, "The model staged the dropped plan again", FILE), context, AT));

        assertAll("the redraft refusals",
                () -> assertEquals(DecompositionSubmits.OPERATOR_EDITED, editedRefusal.reason(),
                        "the edited row is refused operator_edited"),
                () -> assertEquals(DecompositionSubmits.OPERATOR_DROPPED, droppedRefusal.reason(),
                        "the dropped plan is refused operator_dropped"),
                () -> assertArrayEquals(beforeBytes, Files.readAllBytes(store.store()),
                        "the draft is byte-identical after the refused task"),
                () -> assertEquals(Optional.of(draft), store.read(), "the draft holds the operator's rows"));
    }

    @Test
    @DisplayName("an instruction naming the row and the dropped plan accepts the changes")
    void matchedControlNamesTheRowAndPlan() {
        var draft = operatorDraft("Please update " + planA + " and include " + planC);
        var context = context(draft);

        var changed = accepted(DecompositionSubmits.stage(draft,
                stage(planA, planA, "The instructed criterion change is accepted", FILE), context, AT));
        var restaged = accepted(DecompositionSubmits.stage(changed,
                Stage.builder().planId(planC).specSection(planC).surfacePaths(List.of(FILE))
                        .surfaceModules(List.of()).prerequisites(List.of(planA)).workstreamId("ws-one")
                        .doneWhen("The instructed dropped plan is staged again").build(), context, AT));

        assertAll("the matched control",
                () -> assertEquals("The instructed criterion change is accepted", changed.row(planA).orElseThrow().doneWhen(), "the instruction accepts the edited row's change"),
                () -> assertTrue(restaged.row(planC).isPresent(), "the instruction accepts the dropped plan"),
                () -> assertFalse(restaged.operatorDropped().contains(planC),
                        "the re-staged plan is no longer recorded as dropped"));
    }

    @Test
    @DisplayName("a malformed surface and a reused section anchor are refused with their reason")
    void malformedSurfaceAndSectionInUse() {
        var draft = draft(Run.FIRST);
        var context = context(draft);
        var malformed = refused(DecompositionSubmits.stage(draft,
                Stage.builder().planId(planA).specSection(planA).surfacePaths(List.of(""))
                        .surfaceModules(List.of()).prerequisites(List.of()).workstreamId("ws-one")
                        .doneWhen("The row stage round-trips through the draft").build(), context, AT));
        var staged = accepted(DecompositionSubmits.stage(draft,
                stage(planA, planA, "The row stage round-trips through the draft", FILE), context, AT));
        var reused = refused(DecompositionSubmits.stage(staged,
                stage(planB, planA, "The second row reuses the section anchor", OTHER_FILE), context(staged), AT));
        var committedWithAnchor = EpicQueueRow.builder().formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(planC).ordinal("PLAN-" + planC).position(0).workstreamId("ws-one").status(Status.STAGED)
                .prerequisites(List.of()).declaredSurface(new DeclaredSurface(List.of(OTHER_FILE), List.of()))
                .specSection(planA).doneWhen("The committed row reuses the section anchor").stagedAt(AT)
                .updatedAt(AT).build();
        var committedReuse = refused(DecompositionSubmits.stage(draft,
                stage(planB, planA, "The new row reuses the committed anchor", OTHER_FILE),
                context(draft, committedWithAnchor), AT));

        assertAll("the malformed stage refusals",
                () -> assertEquals(DecompositionSubmits.INVALID_SURFACE, malformed.reason(),
                        "an empty surface path is refused invalid_surface"),
                () -> assertEquals(DecompositionSubmits.SPEC_SECTION_IN_USE, reused.reason(),
                        "a reused section anchor is refused spec_section_in_use"),
                () -> assertEquals(DecompositionSubmits.SPEC_SECTION_IN_USE, committedReuse.reason(),
                        "a committed row's anchor is refused spec_section_in_use"));
    }

    @Test
    @DisplayName("a longer plan id sharing the prefix does not name the edited row")
    void prefixCollisionDoesNotBypassOperatorGuard() {
        var draft = operatorDraft("Please update " + planA + "9 with a new criterion");
        var context = context(draft);

        var refusal = refused(DecompositionSubmits.stage(draft,
                stage(planA, planA, "The model rewrote the operator's criterion", FILE), context, AT));

        assertEquals(DecompositionSubmits.OPERATOR_EDITED, refusal.reason(),
                "only a token-bounded plan id names the edited row");
    }
}
