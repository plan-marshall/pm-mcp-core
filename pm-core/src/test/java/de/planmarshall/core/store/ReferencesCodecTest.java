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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Error;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.store.OutlineRecord.AffectedFile;
import de.planmarshall.core.store.OutlineRecord.ChangeType;
import de.planmarshall.core.store.OutlineRecord.Deliverable;
import de.planmarshall.core.store.OutlineRecord.ExecutionMode;
import de.planmarshall.core.store.OutlineRecord.FileIntent;
import de.planmarshall.core.store.OutlineRecord.Profile;
import de.planmarshall.core.store.OutlineRecord.Verification;
import de.planmarshall.core.store.ReferencesRecord.CapturedChanges;
import de.planmarshall.core.store.ReferencesRecord.CapturedPath;
import de.planmarshall.core.store.ReferencesRecord.Derived;
import de.planmarshall.core.store.ReferencesRecord.Phase;
import de.planmarshall.core.store.ReferencesRecord.Provenance;
import de.planmarshall.core.store.ReferencesRecord.RealizedRename;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesRecord.State;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;

/**
 * The {@code references.json} record and its strict codec ({@link ReferencesRecord}, {@link ReferencesCodec}): the
 * schema-valid round trip of the full and the minimal record, the refusals of an unknown member, a head on a
 * non-measured state and a partial size, the initial record and its {@code captured_changes} factory, and the
 * derivation of declared and derived files from an outline.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
@DisplayName("References record and codec")
class ReferencesCodecTest {

    private static final String SCHEMA = "de/planmarshall/core/store/references.schema.json";
    private static final Path FILE = Path.of("references.json");
    private static final Instant AT = Instant.parse("2026-12-21T10:15:30Z");

    private static String path() {
        return "pm-core/src/main/java/" + Generators.letterStrings(4, 10).next() + ".java";
    }

    private static String commit() {
        var text = new StringBuilder(40);
        for (var index = 0; index < 40; index++) {
            text.append(Character.forDigit(Generators.integers(0, 15).next(), 16));
        }
        return text.toString();
    }

    private static ReferencesRecord fullRecord() {
        var expected = path();
        var conditional = path();
        var readOnly = path();
        var realized = path();
        var capturedPath = new CapturedPath(path(), " M", "deleted");
        return ReferencesRecord.builder()
                .declaredFiles(List.of(expected, conditional))
                .derivedFiles(new Derived(List.of(expected), List.of(conditional), List.of(readOnly)))
                .unplannedChanges(List.of(UnplannedChange.builder()
                        .path(realized).provenance(Provenance.TASK).taskId("TASK-001")
                        .loopBackIteration(1).phase(Phase.PHASE_5_EXECUTE).recordedAt(AT).build()))
                .realizedFiles(List.of(realized))
                .realizedRenames(List.of(new RealizedRename("a.txt", "b.txt")))
                .realizedState(RealizedState.builder()
                        .state(State.MEASURED).baseRef(commit()).baseCommitsBehind(2).capturedAt(AT)
                        .head(commit()).filesTotal(3).insertionsTotal(12).deletionsTotal(4).build())
                .capturedChanges(CapturedChanges.builder()
                        .capturedAt(AT).snapshotSha(commit()).baseRef(commit())
                        .paths(List.of(capturedPath)).commitsAhead(List.of(commit())).build())
                .build();
    }

    private static ReferencesRecord minimalRecord() {
        return ReferencesRecord.builder()
                .declaredFiles(List.of())
                .derivedFiles(Derived.empty())
                .unplannedChanges(List.of())
                .realizedFiles(List.of())
                .realizedRenames(List.of())
                .realizedState(RealizedState.notCaptured())
                .capturedChanges(null)
                .build();
    }

    private static List<Error> violations(String document) {
        return SchemaValidation.validate(SchemaValidation.compile(SchemaResource.text(SCHEMA)), document);
    }

    private static void assertPassesSchema(ReferencesRecord references) {
        assertEquals(List.of(), violations(new String(ReferencesCodec.write(references), StandardCharsets.UTF_8)),
                "The written record passes the schema");
    }

    @Test
    @DisplayName("round-trips the full record and passes the schema")
    void fullRecordRoundTrip() {
        var references = fullRecord();

        var document = ReferencesCodec.write(references);

        assertAll("The full record",
                () -> assertEquals(references, ReferencesCodec.read(FILE, document),
                        "The full record round-trips through the codec"),
                () -> assertPassesSchema(references));
    }

    @Test
    @DisplayName("round-trips the minimal record with the required members")
    void minimalRecordRoundTrip() {
        var references = minimalRecord();

        assertAll("The minimal record",
                () -> assertEquals(references, ReferencesCodec.read(FILE, ReferencesCodec.write(references)),
                        "The minimal record round-trips"),
                () -> assertPassesSchema(references));
    }

    @Test
    @DisplayName("round-trips an unplanned change with null task id and loop-back iteration")
    void unplannedChangeWithNullFieldsRoundTrip() {
        var change = UnplannedChange.builder()
                .path(path()).provenance(Provenance.FINALIZE).taskId(null).loopBackIteration(null)
                .phase(Phase.PHASE_6_FINALIZE).recordedAt(AT).build();
        var references = ReferencesRecord.builder()
                .declaredFiles(List.of()).derivedFiles(Derived.empty()).unplannedChanges(List.of(change))
                .realizedFiles(List.of()).realizedRenames(List.of())
                .realizedState(RealizedState.notCaptured()).capturedChanges(null).build();

        var document = ReferencesCodec.write(references);

        assertAll("The nullable unplanned members",
                () -> assertEquals(references, ReferencesCodec.read(FILE, document),
                        "The null task id and loop-back iteration round-trip"),
                () -> assertPassesSchema(references));
    }

    @Test
    @DisplayName("round-trips the remediation round of a loop-back change and refuses it beside another provenance")
    void unplannedChangeOfARemediationRoundRoundTrip() {
        var remediation = new RemediationRound(Generators.enumValues(RemediationClass.class).next(),
                Generators.integers(1, 9).next());
        var change = UnplannedChange.builder().path(path()).provenance(Provenance.LOOP_BACK).remediation(remediation)
                .phase(Phase.PHASE_5_EXECUTE).recordedAt(AT);
        var references = ReferencesRecord.builder()
                .declaredFiles(List.of()).derivedFiles(Derived.empty()).unplannedChanges(List.of(change.build()))
                .realizedFiles(List.of()).realizedRenames(List.of())
                .realizedState(RealizedState.notCaptured()).capturedChanges(null).build();

        var read = ReferencesCodec.read(FILE, ReferencesCodec.write(references));
        var ofATask = change.provenance(Provenance.TASK).taskId("TASK-001");
        var documentOfATask = new String(ReferencesCodec.write(references), StandardCharsets.UTF_8)
                .replace("\"provenance\":\"loop_back\"", "\"provenance\":\"task\"");

        assertAll("The remediation round of a change",
                () -> assertEquals(remediation, read.unplannedChanges().getFirst().remediation(),
                        "The class and round round-trip"),
                () -> assertPassesSchema(references),
                () -> assertThrows(IllegalArgumentException.class, ofATask::build,
                        "A task's change names no remediation round"),
                () -> assertFalse(violations(documentOfATask).isEmpty(),
                        "The schema refuses a round of a task's change"));
    }

    @Test
    @DisplayName("refuses a document missing a nested required member")
    void refusesMissingNestedRequiredMember() {
        var document = new String(ReferencesCodec.write(fullRecord()), StandardCharsets.UTF_8);
        var derived = document.replaceFirst(",\"read_only_references\":\\[[^]]*]", "");
        var realized = document.replaceFirst("\"state\":\"measured\",", "");
        var unplanned = document.replaceFirst("\"path\":\"[^\"]+\",", "");
        var captured = document.replaceFirst("\"snapshot_sha\":\"[0-9a-f]{40}\",", "");

        assertAll("The nested required members",
                () -> assertThrows(StoreRefusal.class,
                        () -> ReferencesCodec.read(FILE, derived.getBytes(StandardCharsets.UTF_8)),
                        "A derived_files without read_only_references is refused"),
                () -> assertThrows(StoreRefusal.class,
                        () -> ReferencesCodec.read(FILE, realized.getBytes(StandardCharsets.UTF_8)),
                        "A realized_state without state is refused"),
                () -> assertThrows(StoreRefusal.class,
                        () -> ReferencesCodec.read(FILE, unplanned.getBytes(StandardCharsets.UTF_8)),
                        "An unplanned change without path is refused"),
                () -> assertThrows(StoreRefusal.class,
                        () -> ReferencesCodec.read(FILE, captured.getBytes(StandardCharsets.UTF_8)),
                        "A captured_changes without snapshot_sha is refused"));
    }

    @Test
    @DisplayName("refuses an undeclared nested member")
    void refusesUndeclaredNestedMember() {
        var document = new String(ReferencesCodec.write(fullRecord()), StandardCharsets.UTF_8);
        var nested = document.replaceFirst("\"realized_state\":\\{", "\"realized_state\":{\"unexpected\":1,");

        var refused = assertThrows(StoreRefusal.class,
                () -> ReferencesCodec.read(FILE, nested.getBytes(StandardCharsets.UTF_8)),
                "An undeclared nested member is refused");

        assertTrue(refused.getMessage().contains("undeclared field 'unexpected'"),
                "The refusal names the nested member");
    }

    @Test
    @DisplayName("refuses an undeclared member")
    void refusesUndeclaredMember() {
        var document = new String(ReferencesCodec.write(fullRecord()), StandardCharsets.UTF_8);
        var withUndeclared = document.replaceFirst("\\{", "{\"unexpected\":1,");

        var refused = assertThrows(StoreRefusal.class,
                () -> ReferencesCodec.read(FILE, withUndeclared.getBytes(StandardCharsets.UTF_8)),
                "An undeclared member is refused");

        assertTrue(refused.getMessage().contains("undeclared field 'unexpected'"),
                "The refusal names the undeclared member");
    }

    @Test
    @DisplayName("refuses a head on a state other than measured and a partial size")
    void refusesHeadOnUnmeasuredStateAndPartialSize() {
        var document = new String(ReferencesCodec.write(fullRecord()), StandardCharsets.UTF_8);
        var unmeasuredWithHead = document.replace("\"state\":\"measured\"", "\"state\":\"unresolved\"")
                .replace("\"cause\":null", "\"cause\":\"pending\"");
        var partialSize = document.replaceFirst("\"deletions_total\":[0-9]+", "\"deletions_total\":null");

        assertAll("The realized state refusals",
                () -> assertThrows(StoreRefusal.class,
                        () -> ReferencesCodec.read(FILE, unmeasuredWithHead.getBytes(StandardCharsets.UTF_8)),
                        "A head on an unmeasured state is refused"),
                () -> assertThrows(StoreRefusal.class,
                        () -> ReferencesCodec.read(FILE, partialSize.getBytes(StandardCharsets.UTF_8)),
                        "A partial size is refused"));
    }

    @Test
    @DisplayName("withholds a protected path from the declared files as a value at both entry points")
    void protectedPathIsAValueAtBothEntryPoints() {
        // The path is the contract: a member of the protected family .github/workflows/**.
        var protectedPath = ".github/workflows/ci.yml";
        var normalPath = path();
        var deliverable = Deliverable.builder()
                .number(1).title("The deliverable").intentGloss("Changes the behaviour of the deliverable")
                .changeType(ChangeType.FEATURE).executionMode(ExecutionMode.AUTOMATED)
                .domain("java-core").module("pm-core").depends(List.of())
                .profiles(List.of(Profile.IMPLEMENTATION))
                .affectedFiles(List.of(new AffectedFile(protectedPath, FileIntent.WRITE_REPLACE, null),
                        new AffectedFile(normalPath, FileIntent.WRITE_NEW, null)))
                .changePerFile("Changes the behaviour the deliverable describes")
                .verification(List.of(new Verification("mvn test", "the test is green")))
                .satisfies(List.of("AC-1")).build();
        var outline = new OutlineRecord("A summary long enough for the outline rule", null, List.of(deliverable));
        var captured = CapturedChanges.builder()
                .capturedAt(AT).snapshotSha(commit()).baseRef(commit())
                .paths(List.of(new CapturedPath(protectedPath, " M", "deleted")))
                .commitsAhead(List.of(commit())).build();

        var footprint = ReferencesRecord.deriveFootprint(outline);
        var declared = ReferencesRecord.initialDeclared(captured, List.of(protectedPath, normalPath));
        var initial = ReferencesRecord.initial(captured, List.of(protectedPath, normalPath));

        assertAll("The outline entry point",
                () -> assertEquals(List.of(normalPath), footprint.declaredFiles(),
                        "The outline's protected path is not declared"),
                () -> assertEquals(List.of(protectedPath), footprint.protectedPaths(),
                        "The outline footprint names the protected path"),
                () -> assertEquals(List.of(protectedPath, normalPath),
                        footprint.derivedFiles().expectedModifications(),
                        "The derived key keeps the protected path"));
        assertAll("The local_changes entry point",
                () -> assertEquals(List.of(normalPath), declared.declaredFiles(),
                        "The captured protected path is not declared"),
                () -> assertEquals(List.of(protectedPath), declared.protectedPaths(),
                        "The creation value names the protected path"),
                () -> assertEquals(List.of(normalPath), initial.declaredFiles(),
                        "The initial record declares the same files"),
                () -> assertEquals(captured, initial.capturedChanges(),
                        "The captured evidence keeps the protected path"));
    }

    @Test
    @DisplayName("an outline without a protected path names none (matched control)")
    void unprotectedOutlineNamesNoProtectedPath() {
        var normalPath = path();

        var declared = ReferencesRecord.initialDeclared(CapturedChanges.builder()
                .capturedAt(AT).snapshotSha(commit()).baseRef(commit())
                .paths(List.of(new CapturedPath(normalPath, " M", "deleted")))
                .commitsAhead(List.of()).build(), List.of());

        assertAll("The value without a protected path",
                () -> assertEquals(List.of(normalPath), declared.declaredFiles(),
                        "The unprotected path should be declared"),
                () -> assertTrue(declared.protectedPaths().isEmpty(),
                        "No protected path should be named"));
    }

    @Test
    @DisplayName("the record and the footprint value refuse a protected path handed to them as declared")
    void constructorsRefuseDeclaredProtectedPath() {
        // The path is the contract: a member of the protected family .github/workflows/**.
        var protectedPath = ".github/workflows/ci.yml";

        assertAll("The constructor invariant",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReferencesRecord.builder()
                                .declaredFiles(List.of(protectedPath)).derivedFiles(Derived.empty())
                                .unplannedChanges(List.of()).realizedFiles(List.of()).realizedRenames(List.of())
                                .realizedState(RealizedState.notCaptured()).capturedChanges(null).build(),
                        "The record constructor refuses declared protected paths"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ReferencesRecord.OutlineFootprint(List.of(protectedPath), Derived.empty(),
                                List.of()),
                        "The footprint value refuses declared protected paths"));
    }

    @Test
    @DisplayName("writes the initial not_captured record")
    void initialRecordIsNotCaptured() {
        var references = ReferencesRecord.initial(null, List.of());

        assertAll("The initial record",
                () -> assertEquals(State.NOT_CAPTURED, references.realizedState().state(),
                        "The initial state is not_captured"),
                () -> assertNull(references.realizedState().cause(), "The state carries no cause"),
                () -> assertTrue(references.declaredFiles().isEmpty(), "The declared files are empty"),
                () -> assertNull(references.capturedChanges(), "No captured changes are carried"),
                () -> assertPassesSchema(references));
    }

    @Test
    @DisplayName("derives the declared files of a local_changes plan and leaves another plan null")
    void factoryForLocalChangesPlan() {
        var first = path();
        var second = path();
        var captured = CapturedChanges.builder()
                .capturedAt(AT).snapshotSha(commit()).baseRef(commit())
                .paths(List.of(new CapturedPath(first, "M ", "deleted")))
                .commitsAhead(List.of(commit())).build();

        var local = ReferencesRecord.initial(captured, List.of(first, second));
        var other = ReferencesRecord.initial(null, List.of());

        assertAll("The factory",
                () -> assertEquals(List.of(first, second), local.declaredFiles(),
                        "Declared files unite captured paths and commits ahead"),
                () -> assertEquals(captured, local.capturedChanges(),
                        "The local_changes plan copies its captured changes"),
                () -> assertTrue(other.declaredFiles().isEmpty(),
                        "Another plan declares nothing at creation"),
                () -> assertNull(other.capturedChanges(),
                        "Another plan writes captured_changes null"));
    }

    @Test
    @DisplayName("derives the three disjoint keys with a write-conditional path in its own key")
    void derivesFootprintFromOutline() {
        var write = path();
        var conditional = path();
        var readOnly = path();
        var deleted = path();
        var deliverable = Deliverable.builder()
                .number(1).title("The deliverable").intentGloss("Changes the behaviour of the deliverable")
                .changeType(ChangeType.FEATURE).executionMode(ExecutionMode.AUTOMATED)
                .domain("java-core").module("pm-core").depends(List.of())
                .profiles(List.of(Profile.IMPLEMENTATION))
                .affectedFiles(List.of(
                        new AffectedFile(write, FileIntent.WRITE_REPLACE, null),
                        new AffectedFile(conditional, FileIntent.WRITE_CONDITIONAL, "the gate"),
                        new AffectedFile(readOnly, FileIntent.READ, null),
                        new AffectedFile(deleted, FileIntent.DELETE, null)))
                .changePerFile("Changes the behaviour the deliverable describes")
                .verification(List.of(new Verification("mvn test", "the test is green")))
                .satisfies(List.of("AC-1")).build();
        var outline = new OutlineRecord("A summary long enough for the outline rule", null, List.of(deliverable));

        var footprint = ReferencesRecord.deriveFootprint(outline);

        assertAll("The derived footprint",
                () -> assertEquals(List.of(write, deleted), footprint.derivedFiles().expectedModifications(),
                        "The mutating files are expected modifications"),
                () -> assertEquals(List.of(conditional), footprint.derivedFiles().conditionalModifications(),
                        "The write-conditional path is in its own key"),
                () -> assertEquals(List.of(readOnly), footprint.derivedFiles().readOnlyReferences(),
                        "The read-only path is its own key"),
                () -> assertEquals(List.of(write, conditional, deleted), footprint.declaredFiles(),
                        "Declared files are expected and conditional paths"),
                () -> assertFalse(new HashSet<>(footprint.derivedFiles().expectedModifications())
                        .contains(conditional),
                        "The conditional path is disjoint from expected"));
    }
}
