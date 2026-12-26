/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.classification;

import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.easymock.Capture;
import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.OutlineRecord;

/**
 * The surgical bypass predicate of the Phase 3 Q-Gate ({@link QgateBypass}): each of its three conditions alone keeps
 * the gate running, all three bypass it, and only a bypass writes the audit record.
 */
@EnableGeneratorController
@DisplayName("Q-Gate surgical bypass")
class QgateBypassTest {

    private static String path() {
        return "pm-core/src/main/java/" + Generators.letterStrings(4, 12).next() + ".java";
    }

    private static OutlineRecord.Deliverable deliverable(int number, List<String> paths) {
        return OutlineRecord.Deliverable.builder().number(number).title(Generators.letterStrings(5, 20).next())
                .intentGloss(Generators.letterStrings(8, 30).next()).changeType(OutlineRecord.ChangeType.BUG_FIX)
                .executionMode(OutlineRecord.ExecutionMode.AUTOMATED).domain("core").module("pm-core")
                .depends(List.of()).designNotes(null).profiles(List.of(OutlineRecord.Profile.IMPLEMENTATION))
                .affectedFiles(paths.stream()
                        .map(file -> new OutlineRecord.AffectedFile(file, OutlineRecord.FileIntent.WRITE_REPLACE, null))
                        .toList())
                .changePerFile(Generators.letterStrings(12, 40).next()).verification(List.of())
                .satisfies(List.of()).build();
    }

    private static OutlineRecord outline(OutlineRecord.Deliverable... deliverables) {
        return new OutlineRecord(Generators.letterStrings(20, 40).next(), null, List.of(deliverables));
    }

    private static List<String> paths(int count) {
        var paths = new ArrayList<String>();
        for (var index = 0; index < count; index++) {
            paths.add(index + "/" + path());
        }
        return paths;
    }

    @ParameterizedTest
    @EnumSource(value = ChangeType.class, names = {"BUG_FIX", "TECH_DEBT", "VERIFICATION"})
    @DisplayName("bypasses one deliverable of three files for a bypassing change type")
    void bypassesWhenAllThreeHold(ChangeType changeType) {
        var decision = QgateBypass.decide(outline(deliverable(1, paths(3))), changeType);

        assertAll("The bypass",
                () -> assertTrue(decision.bypassed(), "All three conditions bypass the gate"),
                () -> assertEquals(1, decision.deliverableCount(), "The decision names one deliverable"),
                () -> assertEquals(3, decision.affectedFiles(), "The decision names three affected files"),
                () -> assertEquals(changeType, decision.changeType(), "The decision names the change type"));
    }

    @ParameterizedTest
    @EnumSource(ChangeType.class)
    @DisplayName("bypasses for bug_fix, tech_debt and verification alone (the three types are the contract)")
    void bypassesForTheThreeTypesAlone(ChangeType changeType) {
        var bypassing = Set.of(ChangeType.BUG_FIX, ChangeType.TECH_DEBT, ChangeType.VERIFICATION);

        var decision = QgateBypass.decide(outline(deliverable(1, paths(1))), changeType);

        assertEquals(bypassing.contains(changeType), decision.bypassed(),
                "Only the three types bypass the gate");
    }

    @Test
    @DisplayName("runs the gate for two deliverables and for four affected files")
    void runsForCountAndFiles() {
        var twoDeliverables = QgateBypass.decide(outline(deliverable(1, paths(1)), deliverable(2, paths(1))),
                ChangeType.BUG_FIX);
        var fourFiles = QgateBypass.decide(outline(deliverable(1, paths(4))), ChangeType.BUG_FIX);

        assertAll("The conditions alone",
                () -> assertFalse(twoDeliverables.bypassed(), "Two deliverables keep the gate running"),
                () -> assertEquals(2, twoDeliverables.deliverableCount(), "Both deliverables are counted"),
                () -> assertFalse(fourFiles.bypassed(), "Four affected files keep the gate running"),
                () -> assertEquals(4, fourFiles.affectedFiles(), "The four files are counted"));
    }

    private static OutlineRecord.Deliverable deleting(String path) {
        return OutlineRecord.Deliverable.builder().number(1).title(Generators.letterStrings(5, 20).next())
                .intentGloss(Generators.letterStrings(8, 30).next()).changeType(OutlineRecord.ChangeType.TECH_DEBT)
                .executionMode(OutlineRecord.ExecutionMode.AUTOMATED).domain("core").module("pm-core")
                .depends(List.of()).designNotes(null).profiles(List.of(OutlineRecord.Profile.IMPLEMENTATION))
                .affectedFiles(List.of(new OutlineRecord.AffectedFile(path, OutlineRecord.FileIntent.DELETE, null)))
                .changePerFile(Generators.letterStrings(12, 40).next()).verification(List.of())
                .satisfies(List.of()).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"pm-core/src/main/java/**", "pm-core/src/main/java/*.java", "pm-core/src/main/java/",
            "pm-core/src/main/java/A?.java", "pm-core/src/main/java/[AB].java", "pm-core/src/{main,test}/A.java"})
    @DisplayName("runs the gate for one tech_debt deliverable with one delete glob or directory form")
    void globDoesNotBypass(String form) {
        // The forms are the contract: a glob metacharacter or a trailing slash names an unknown number of files.
        var decision = QgateBypass.decide(outline(deleting(form)), ChangeType.TECH_DEBT);

        assertAll("The glob over a source tree",
                () -> assertFalse(decision.bypassed(), "A glob is no count of at most three files"),
                () -> assertTrue(decision.affectedFiles() > QgateBypass.MAX_AFFECTED_FILES,
                        "An unexpanded form counts as more than three"));
    }

    @Test
    @DisplayName("counts a glob by the expansion handed in, so one that names two files bypasses")
    void expandedGlobIsCountedByItsPaths() {
        var form = "pm-core/src/main/java/**";
        var narrow = Map.of(form, List.of(path(), path()));
        var wide = Map.of(form, paths(4));
        AuditSink sink = createMock(AuditSink.class);
        sink.append(EasyMock.anyObject());
        expectLastCall().once();
        replay(sink);

        var bypassed = QgateBypass.decide(outline(deleting(form)), ChangeType.TECH_DEBT, narrow, sink);
        var gated = QgateBypass.decide(outline(deleting(form)), ChangeType.TECH_DEBT, wide);

        verify(sink);
        assertAll("The expanded glob",
                () -> assertTrue(bypassed.bypassed(), "Two expanded files stay within the limit"),
                () -> assertEquals(2, bypassed.affectedFiles(), "The expansion's paths are counted"),
                () -> assertFalse(gated.bypassed(), "Four expanded files run the gate"),
                () -> assertEquals(4, gated.affectedFiles(), "The wide expansion counts four"));
    }

    @Test
    @DisplayName("counts a directory without a trailing slash by the expansion that shows it")
    void directoryWithoutSlashIsCountedByItsExpansion() {
        // The form is the contract: a directory path the outline names without its trailing slash.
        var directory = "pm-core/src/main/java";
        var files = paths(4).stream().map(file -> directory + "/" + file).toList();

        var gated = QgateBypass.decide(outline(deleting(directory)), ChangeType.TECH_DEBT,
                Map.of(directory, files));
        var slashed = QgateBypass.decide(outline(deleting(directory)), ChangeType.TECH_DEBT,
                Map.of(directory + "/", files));
        var narrow = QgateBypass.decide(outline(deleting(directory)), ChangeType.TECH_DEBT,
                Map.of(directory, files.subList(0, 2)));
        var file = QgateBypass.decide(outline(deleting(directory)), ChangeType.TECH_DEBT,
                Map.of(directory, List.of()));

        assertAll("The directory without a trailing slash",
                () -> assertEquals(4, gated.affectedFiles(), "The files of the directory are counted"),
                () -> assertFalse(gated.bypassed(), "Four files run the gate"),
                () -> assertEquals(4, slashed.affectedFiles(), "An expansion keyed with a slash counts too"),
                () -> assertEquals(2, narrow.affectedFiles(), "A directory of two files counts two"),
                () -> assertTrue(narrow.bypassed(), "Two files stay within the limit"),
                () -> assertEquals(1, file.affectedFiles(), "An empty expansion leaves the path itself"));
    }

    @Test
    @DisplayName("runs the gate for a deliverable that names no affected file")
    void noAffectedFileDoesNotBypass() {
        var decision = QgateBypass.decide(outline(deliverable(1, List.of())), ChangeType.TECH_DEBT);

        assertAll("The deliverable without a file",
                () -> assertFalse(decision.bypassed(), "No affected file is no surgical change"),
                () -> assertEquals(0, decision.affectedFiles(), "The count of files is zero"));
    }

    @Test
    @DisplayName("counts a path that is named twice once")
    void countsDistinctPaths() {
        var files = paths(3);
        var repeated = new ArrayList<>(files);
        repeated.add(files.getFirst());

        var decision = QgateBypass.decide(outline(deliverable(1, repeated)), ChangeType.TECH_DEBT);

        assertAll("The distinct paths",
                () -> assertEquals(3, decision.affectedFiles(), "A repeated path counts once"),
                () -> assertTrue(decision.bypassed(), "Three distinct files bypass the gate"));
    }

    @Test
    @DisplayName("writes the audit record phase-3-outline:qgate-bypass for a bypass (the record name is the contract)")
    void recordsBypass() {
        AuditSink sink = createMock(AuditSink.class);
        Capture<AuditEvent> appended = newCapture();
        sink.append(capture(appended));
        expectLastCall().once();
        replay(sink);

        var decision = QgateBypass.decide(outline(deliverable(1, paths(2))), ChangeType.VERIFICATION, sink);

        verify(sink);
        assertAll("The audit record",
                () -> assertTrue(decision.bypassed(), "The recorded decision is a bypass"),
                () -> assertEquals("phase-3-outline:qgate-bypass", appended.getValue().event(),
                        "The record carries the bypass name"),
                () -> assertEquals(AuditEvent.CATEGORY_TRANSITION, appended.getValue().category(),
                        "The record is a transition record"),
                () -> assertEquals(Map.of(QgateBypass.DETAIL_DELIVERABLE_COUNT, 1,
                                QgateBypass.DETAIL_AFFECTED_FILES, 2,
                                QgateBypass.DETAIL_CHANGE_TYPE, "verification"),
                        appended.getValue().details(), "The record names the three values"));
    }

    @Test
    @DisplayName("writes no audit record when the gate runs")
    void recordsNothingWhenTheGateRuns() {
        AuditSink sink = createMock(AuditSink.class);
        replay(sink);

        var decision = QgateBypass.decide(outline(deliverable(1, paths(1))), ChangeType.FEATURE, sink);

        verify(sink);
        assertAll("The gate that runs",
                () -> assertFalse(decision.bypassed(), "The gate is not bypassed"),
                () -> assertTrue(decision.auditEvent().isEmpty(), "No audit record is offered"));
    }
}
