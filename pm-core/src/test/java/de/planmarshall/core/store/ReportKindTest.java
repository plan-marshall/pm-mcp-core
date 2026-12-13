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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.ReportEvent.Event;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The report catalogue is the closed set of the schema's {@code kind} enumeration (PM-WF-21): the fifteen kinds, the
 * subject key each derives from its name, the closed kind of detail each carries and the transition that owns it.
 * {@code epic.overlap_found} is no kind of the catalogue, and a kind outside the enumeration is refused by the codec.
 * <p>
 * The expected kinds are derived from the schema file at run time, never copied, so a kind added to the file and not to
 * the catalogue fails this test.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Report kind catalogue")
class ReportKindTest {

    /** The class-path location of the schema file is the contract. */
    private static final String SCHEMA = "de/planmarshall/core/store/report-event.schema.json";

    private static final Path FILE = Path.of("reports.jsonl");

    /** The naming rule of a subject key: the wire name of the kind with {@code .} written {@code _}. */
    private static final String SUBJECT_PREFIX = "report.subject.";

    private static List<String> schemaKinds() {
        return SchemaParity.array(SchemaParity.member(SchemaParity.load(SCHEMA), "kind").get("enum")).stream()
                .map(String::valueOf).toList();
    }

    private static Set<String> catalogueKinds() {
        return Arrays.stream(ReportKind.values()).map(ReportKind::wireName).collect(Collectors.toUnmodifiableSet());
    }

    @Test
    @DisplayName("the catalogue is the schema's closed set of kinds, in one order")
    void catalogueIsTheSchemasSet() {
        var kinds = schemaKinds();

        assertAll("the catalogue",
                () -> assertEquals(Set.copyOf(kinds), catalogueKinds(), "the catalogue is the file's set"),
                () -> assertEquals(kinds, Arrays.stream(ReportKind.values()).map(ReportKind::wireName).toList(),
                        "the catalogue follows the file's order"),
                () -> assertEquals(15, ReportKind.values().length, "the catalogue holds the file's fifteen kinds"));
    }

    @Test
    @DisplayName("epic.overlap_found is no kind of the catalogue and no value of the file")
    void overlapFoundIsNoKind() {
        assertAll("the overlap kind",
                () -> assertFalse(catalogueKinds().contains("epic.overlap_found"),
                        "the catalogue carries no overlap kind"),
                () -> assertFalse(schemaKinds().contains("epic.overlap_found"),
                        "the file carries no overlap kind"));
    }

    @Test
    @DisplayName("every subject key follows the naming rule and is a message key")
    void subjectKeysFollowTheNamingRule() {
        for (var kind : ReportKind.values()) {
            var expected = SUBJECT_PREFIX + kind.wireName().replace('.', '_');

            assertAll("the subject key of " + kind.wireName(),
                    () -> assertEquals(expected, kind.subjectKey(), "the subject key follows the naming rule"),
                    () -> assertTrue(ReportText.KEY_FORM.matcher(kind.subjectKey()).matches(),
                            "the subject key is a message key"));
        }
    }

    @Test
    @DisplayName("every kind names the closed kind of its detail and its owner transition")
    void detailKindAndOwnerAreClosed() {
        for (var kind : ReportKind.values()) {
            assertAll("the catalogue row of " + kind.wireName(),
                    () -> assertNotNull(kind.detailKind(), "the kind names a detail kind"),
                    () -> assertFalse(kind.owner().isBlank(), "the kind names its owner transition"));
        }
    }

    @Test
    @DisplayName("the detail kinds are the closed set of the catalogue")
    void detailKindsAreTheClosedSet() {
        Set<ReportDetailKind> used = Arrays.stream(ReportKind.values()).map(ReportKind::detailKind)
                .collect(Collectors.toUnmodifiableSet());

        assertAll("the detail kinds",
                () -> assertEquals(Set.of(ReportDetailKind.COMPLETION_REPORT, ReportDetailKind.PLAN,
                        ReportDetailKind.EPIC, ReportDetailKind.CLEANUP_JOB, ReportDetailKind.TASK_ACTIVITY,
                        ReportDetailKind.NONE), used, "every detail kind has a kind that carries it"),
                () -> assertEquals("none", ReportDetailKind.NONE.wireName(), "the absent detail is 'none'"),
                () -> assertEquals(6, ReportDetailKind.values().length, "the detail kinds are six"));
    }

    @Test
    @DisplayName("a kind outside the enumeration is refused by the codec")
    void kindOutsideTheEnumerationIsRefused() {
        var members = new LinkedHashMap<String, Object>();
        SchemaParity.document(ReportEventCodec.write(CoreGenerators.reportEvents().next()))
                .forEach((name, value) -> members.put(String.valueOf(name), value));
        members.put("kind", "epic.overlap_found");

        assertThrows(StoreRefusal.class,
                () -> ReportEventCodec.read(FILE, SchemaParity.text(members).getBytes(UTF_8)),
                "a kind outside the enumeration is refused");
    }

    @Test
    @DisplayName("a held report names the kind's own detail kind and its owner")
    void reportCarriesTheCataloguesDetail() {
        var kind = ReportKind.PLAN_HOLD_RELEASED;
        var project = "project-" + CoreGenerators.lowerCaseWords(4, 10).next();
        var plan = "plan-" + CoreGenerators.lowerCaseWords(4, 10).next();
        var report = ReportEvent.builder().formatVersion(ReportEvent.FORMAT_VERSION).event(Event.REPORT)
                .at(Instant.parse("2026-12-12T09:00:00Z")).reportId(ReportId.of(1)).kind(kind)
                .from(ReportFrom.plan(project, plan))
                .subject(new ReportText(kind.subjectKey(), Map.of("plan_id", plan)))
                .body(ReportText.bare(kind.bodyKey()))
                .createdAt(Instant.parse("2026-12-12T09:00:00Z")).sentAt(Instant.parse("2026-12-12T09:00:01Z"))
                .detail(kind.detailPath("projects/" + project + "/plans/" + plan + "/status.json"))
                .build();

        assertAll("the report of a kind",
                () -> assertEquals(ReportDetailKind.NONE, kind.detailKind(), "the hold release carries no detail"),
                () -> assertNull(report.detail(), "a kind of no detail writes a null detail"),
                () -> assertEquals("report.body.plan_hold_released", report.body().key(),
                        "the body carries the kind's own key"));
    }
}
