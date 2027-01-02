/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.ArchiveTombstone;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ReportChannel;
import de.planmarshall.core.store.ReportEvent;
import de.planmarshall.core.store.ReportEventCodec;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportId;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * The read side of the report journal (PM-WF-21, Runtime &amp; Interaction Model § Reports to the Operator): the unread
 * list newest first and grouped, the paged list by cursor, the three ways of marking, the taking back and the opening of a detail, each
 * of which calls the journal's one marking act once with the ids, the channel and the device it was given.
 * <p>
 * The wiring is proved over the real journal: the fixtures append their reports and read the events the service wrote
 * through {@link ReportEventCodec}. The journal appends nothing for a report that is read already, so the events cannot
 * show a second call of the act; the tests of the marking therefore count the calls themselves, through a double of the
 * act that hands the one expected call on to the journal and refuses a second. The act's own properties — once per
 * machine, only the reports still unread, never one that arrived since — are the journal's tests and are not proved
 * again here. The dates and the wire names are contract literals; the ids and the texts are generated.
 */
@EnableGeneratorController
@DisplayName("Report service")
class ReportServiceTest {

    /** The instant of the report fixtures' clock, a contract literal the newest-first order is read against. */
    private static final Instant FIRST = Instant.parse("2026-12-01T10:00:00Z");

    /** The later instant of the fixtures' second clock. */
    private static final Instant LATER = FIRST.plusSeconds(3600);

    @TempDir
    Path base;

    private ProjectStore store;
    private ReportJournal journal;
    private ReportService service;

    @BeforeEach
    void wire() {
        store = new ProjectStore(base, identifier("project"));
        journal = new ReportJournal(base, Clock.fixed(FIRST, ZoneOffset.UTC));
        service = new ReportService(journal, locks(), createNiceMock(AuditSink.class), projects());
    }

    /** @return the service over the journal with the given marking act */
    private ReportService service(ReportMarking marking) {
        return new ReportService(journal, marking, locks(), createNiceMock(AuditSink.class), projects());
    }

    /** @return a double of the marking act that admits one call, with these arguments, and hands it to the journal */
    private ReportMarking markingOnce(List<ReportId> ids, ReportChannel channel, @Nullable String device) {
        ReportMarking marking = createMock(ReportMarking.class);
        expect(marking.markRead(anyObject(LockTransaction.class), anyObject(AuditSink.class), eq(ids), eq(channel),
                eq(device))).andDelegateTo((ReportMarking) journal::markRead).once();
        replay(marking);
        return marking;
    }

    @Nested
    @DisplayName("The unread list")
    class UnreadList {

        @Test
        @DisplayName("returns the unread reports only, newest first, grouped by project, epic and plan, with their count")
        void unreadOnlyNewestFirstGrouped() {
            var project = identifier("project");
            var other = identifier("project");
            var epic = identifier("epic");
            var plan = identifier("plan");
            var older = append(ReportKind.PLAN_STARTED, ReportFrom.plan(project, plan), "/api/v1/plans/" + plan);
            var newer = appendLately(ReportKind.PLAN_ENDED, ReportFrom.plan(project, plan), null);
            var epics = append(ReportKind.EPIC_THROUGH, ReportFrom.epic(project, epic), null);
            var projects = append(ReportKind.PROJECT_RELEASED, ReportFrom.project(project), null);
            var elsewhere = append(ReportKind.PROJECT_RELEASED, ReportFrom.project(other), null);
            service.mark(projects.reportId(), ReportChannel.CLI, null);

            var list = service.unread();

            assertAll("the unread list",
                    () -> assertEquals(4, list.unreadCount(), "the count names the four unread reports"),
                    () -> assertEquals(2, list.projects().size(), "the reports of two projects are two groups"),
                    () -> assertEquals(List.of(newer.reportId(), older.reportId()),
                            planReports(list, plan).stream().map(ReportLinks::reportId).toList(),
                            "one plan's reports are ordered newest first"),
                    () -> assertTrue(projectEpics(list, project).stream()
                                    .anyMatch(group -> epic.equals(group.epicId())),
                            "an epic's report is grouped under its epic"),
                    () -> assertTrue(epicReports(list, epic).stream()
                                    .anyMatch(links -> links.reportId().equals(epics.reportId())),
                            "the epic's group holds the epic's report"),
                    () -> assertTrue(list.reports().stream()
                                    .noneMatch(links -> links.reportId().equals(projects.reportId())),
                            "the report marked read is not listed"),
                    () -> assertTrue(list.reports().stream()
                                    .anyMatch(links -> links.reportId().equals(elsewhere.reportId())),
                            "another project's report is listed under its own project"),
                    () -> {
                        var links = reportOf(list, older.reportId());
                        assertEquals(JournalScopeType.WORKSPACE, links.project().scopeType(),
                                "a report's project is addressed in the workspace scope");
                        assertEquals(project, links.project().entity(), "the project address names the project");
                        assertNull(links.epic(), "a plan's report carries no epic address");
                        assertEquals(JournalScopeType.PLAN, links.plan().scopeType(),
                                "a report's plan is addressed in the plan scope");
                        assertEquals(plan, links.plan().entity(), "the plan address names the plan");
                    });
        }

        @Test
        @DisplayName("resolves a report whose subject the cleanup deleted to the deletion with its date")
        void deletedSubject() throws Exception {
            var project = store.projectId();
            var plan = identifier("plan");
            var deletedAt = Instant.parse("2026-12-05T12:00:00Z");
            writeTombstone(plan, deletedAt);
            var report = append(ReportKind.PLAN_ENDED, ReportFrom.plan(project, plan), null);

            var links = service.unread().reports().getFirst();

            assertAll("the deleted subject",
                    () -> assertEquals(report.reportId(), links.reportId(), "the report stays readable"),
                    () -> assertSame(ReportLinks.State.DELETED, links.state(), "the subject reads as deleted"),
                    () -> assertEquals(deletedAt, links.deletedAt(), "the date of the deletion is the tombstone's"));
        }

        @Test
        @DisplayName("resolves an epic's report whose epic the cleanup deleted to the deletion with its date")
        void deletedEpicSubject() throws Exception {
            var project = store.projectId();
            var epic = identifier("epic");
            var deletedAt = Instant.parse("2026-12-06T12:00:00Z");
            writeEpicTombstone(store.directory(ProjectStore.Directory.EPICS).resolve(epic), epic, deletedAt);
            append(ReportKind.EPIC_THROUGH, ReportFrom.epic(project, epic), null);

            var links = service.unread().reports().getFirst();

            assertAll("the deleted epic",
                    () -> assertSame(ReportLinks.State.DELETED, links.state(), "the epic reads as deleted"),
                    () -> assertEquals(deletedAt, links.deletedAt(), "the date is the epic tombstone's"));
        }

        @Test
        @DisplayName("carries the report's detail link where the kind of the report has one")
        void detailLink() {
            var project = identifier("project");
            var plan = identifier("plan");
            var detail = "/api/v1/plans/" + plan;
            append(ReportKind.PLAN_STARTED, ReportFrom.plan(project, plan), detail);
            append(ReportKind.PROJECT_RELEASED, ReportFrom.project(project), null);

            var list = service.unread();

            assertAll("the detail link",
                    () -> assertEquals(detail, list.reports().stream()
                                    .filter(links -> links.report().kind() == ReportKind.PLAN_STARTED).findFirst()
                                    .orElseThrow().detail().orElseThrow(),
                            "the report with a detail carries its path"),
                    () -> assertTrue(list.reports().stream()
                                    .filter(links -> links.report().kind() == ReportKind.PROJECT_RELEASED).findFirst()
                                    .orElseThrow().detail().isEmpty(),
                            "the report of a kind without a detail carries none"));
        }
    }

    @Nested
    @DisplayName("Marking read")
    class Marking {

        @Test
        @DisplayName("marks one report read through the journal's one act, with the ids, the channel and the device")
        void marksOneReport() {
            var project = identifier("project");
            var report = append(ReportKind.PROJECT_RELEASED, ReportFrom.project(project), null);
            var device = "dev-0123456789ab";

            var marking = markingOnce(List.of(report.reportId()), ReportChannel.WEB, device);

            var announcement = service(marking).mark(report.reportId(), ReportChannel.WEB, device);

            var events = readEvents();
            assertAll("one marking",
                    () -> verify(marking),
                    () -> assertEquals(List.of(report.reportId()),
                            announcement.orElseThrow().ids(), "the payload names the marked report"),
                    () -> assertEquals(ReportService.Announcement.READ_EVENT,
                            announcement.orElseThrow().event(), "the payload is the report.read event"),
                    () -> assertEquals(1, events.size(), "the act appended exactly one read event"),
                    () -> assertEquals(List.of(report.reportId()), events.getFirst().reportIds(),
                            "the event names the report it was given"),
                    () -> assertEquals(ReportChannel.WEB, events.getFirst().channel(),
                            "the event carries the channel it was given"),
                    () -> assertEquals(device, events.getFirst().deviceId(),
                            "the event carries the device it was given"),
                    () -> assertEquals(FIRST, journal.fold().report(report.reportId()).orElseThrow().readAt(),
                            "the journal's clock stamped the one act"));
        }

        @Test
        @DisplayName("marks exactly the ids named, and no other report")
        void marksTheIdsNamed() {
            var project = identifier("project");
            var named = append(ReportKind.PROJECT_RELEASED, ReportFrom.project(project), null);
            var untouched = appendLately(ReportKind.PROJECT_RELEASED, ReportFrom.project(project), null);

            var marking = markingOnce(List.of(named.reportId()), ReportChannel.CLI, null);

            service(marking).mark(List.of(named.reportId()), ReportChannel.CLI, null);

            var fold = journal.fold();
            assertAll("the named ids",
                    () -> verify(marking),
                    () -> assertNotNull(fold.report(named.reportId()).orElseThrow().readAt(),
                            "the named report is read"),
                    () -> assertTrue(fold.report(untouched.reportId()).orElseThrow().unread(),
                            "the report not named stays unread"),
                    () -> assertEquals(1, readEvents().size(), "the act appended exactly one read event"),
                    () -> assertEquals(ReportChannel.CLI, readEvents().getFirst().channel(),
                            "the event carries the channel the marking was given"),
                    () -> assertNull(readEvents().getFirst().deviceId(),
                            "a CLI marking carries no device"));
        }

        @Test
        @DisplayName("marks all shown read in one act: the unread reports the list shows")
        void marksAllShown() {
            var project = identifier("project");
            var first = append(ReportKind.PROJECT_RELEASED, ReportFrom.project(project), null);
            var second = appendLately(ReportKind.PROJECT_RELEASED, ReportFrom.project(project), null);
            var readAlready = append(ReportKind.PROJECT_RELEASED, ReportFrom.project(project), null);
            service.mark(readAlready.reportId(), ReportChannel.CLI, null);

            var device = "dev-0123456789ab";
            var marking = markingOnce(List.of(first.reportId(), second.reportId()), ReportChannel.WEB, device);

            var announcement = service(marking).markAllShown(ReportChannel.WEB, device);

            var events = readEvents();
            assertAll("all shown",
                    () -> verify(marking),
                    () -> assertEquals(List.of(first.reportId(), second.reportId()),
                            announcement.orElseThrow().ids(), "the payload names the reports the list showed"),
                    () -> assertEquals(2, events.size(), "the first marking and this one are two events"),
                    () -> assertEquals(ReportChannel.WEB, events.getLast().channel(),
                            "the event carries the channel all shown was given"),
                    () -> assertEquals(device, events.getLast().deviceId(),
                            "the event carries the device all shown was given"),
                    () -> assertEquals(0, journal.fold().unread().size(), "no report is unread afterwards"));
        }

        @Test
        @DisplayName("appends nothing when every report is read already")
        void nothingToMark() {
            var project = identifier("project");
            var report = append(ReportKind.PROJECT_RELEASED, ReportFrom.project(project), null);
            service.mark(report.reportId(), ReportChannel.CLI, null);

            assertAll("an empty marking",
                    () -> assertTrue(service.mark(report.reportId(), ReportChannel.CLI, null).isEmpty(),
                            "a second marking of a read report appends nothing"),
                    () -> assertTrue(service.markAllShown(ReportChannel.CLI, null).isEmpty(),
                            "marking all shown with nothing unread appends nothing"),
                    () -> assertEquals(1, readEvents().size(), "only the first marking appended an event"));
        }
    }

    @Nested
    @DisplayName("Taking a read back")
    class TakingBack {

        @Test
        @DisplayName("lists the named reports as unread again and answers the payload of the report.unread event")
        void takesBack() {
            var project = identifier("project");
            var device = "dev-0123456789ab";
            var taken = append(ReportKind.PROJECT_RELEASED, ReportFrom.project(project), null);
            var left = append(ReportKind.PROJECT_RELEASED, ReportFrom.project(project), null);
            service.markAllShown(ReportChannel.CLI, null);

            var announcement = service.markUnread(List.of(taken.reportId(), ReportId.of(999)), ReportChannel.WEB,
                    device).orElseThrow();

            assertAll("the read taken back",
                    // contract: the wire name of the event
                    () -> assertEquals("report.unread", announcement.event(), "the payload is report.unread"),
                    () -> assertEquals(List.of(taken.reportId()), announcement.ids(),
                            "the payload names the report taken back alone"),
                    () -> assertEquals(List.of(taken.reportId()),
                            service.unread().reports().stream().map(ReportLinks::reportId).toList(),
                            "the unread list shows it again"),
                    () -> assertEquals(1, service.page(null, 10).unreadCount(), "the page counts it as unread"),
                    () -> assertFalse(journal.fold().report(left.reportId()).orElseThrow().unread(),
                            "the report not named stays read"));
        }

        @Test
        @DisplayName("answers nothing for a report that is unread already, and refuses an act that names none")
        void nothingToTakeBack() {
            var report = append(ReportKind.PROJECT_RELEASED, ReportFrom.project(identifier("project")), null);
            List<ReportId> none = List.of();

            assertAll("nothing to take back",
                    () -> assertTrue(service.markUnread(List.of(report.reportId()), ReportChannel.CLI, null).isEmpty(),
                            "an unread report gives no event"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> service.markUnread(none, ReportChannel.CLI, null),
                            "the act names at least one report"));
        }

        @Test
        @DisplayName("refuses the payload of another event")
        void payloadOfAnotherEvent() {
            var report = append(ReportKind.PROJECT_RELEASED, ReportFrom.project(identifier("project")), null);

            assertThrows(IllegalArgumentException.class, () -> ReportService.Announcement.unread(report),
                    "a report event has no report.unread payload");
        }
    }

    @Nested
    @DisplayName("Opening a detail")
    class OpeningDetail {

        @Test
        @DisplayName("marks the report read through the same act and answers its representation")
        void openMarksRead() {
            var project = identifier("project");
            var plan = identifier("plan");
            var report = append(ReportKind.PLAN_STARTED, ReportFrom.plan(project, plan), "/api/v1/plans/" + plan);

            var device = "dev-0123456789ab";
            var marking = markingOnce(List.of(report.reportId()), ReportChannel.WEB, device);

            var opened = service(marking).open(report.reportId(), ReportChannel.WEB, device);

            var events = readEvents();
            assertAll("the opened detail",
                    () -> verify(marking),
                    () -> assertEquals(report.reportId(), opened.orElseThrow().reportId(),
                            "the detail answers the report it opened"),
                    () -> assertEquals(1, events.size(), "the opening appended exactly one read event"),
                    () -> assertEquals(List.of(report.reportId()), events.getFirst().reportIds(),
                            "the event names the opened report"),
                    () -> assertEquals(ReportChannel.WEB, events.getFirst().channel(),
                            "the event carries the channel of the opening"),
                    () -> assertEquals(device, events.getFirst().deviceId(),
                            "the event carries the device of the opening"),
                    () -> assertNotNull(journal.fold().report(report.reportId()).orElseThrow().readAt(),
                            "the opened report is read"));
        }

        @Test
        @DisplayName("answers nothing for a report the journal does not hold and marks nothing")
        void openUnknownReport() {
            assertAll("an unknown detail",
                    () -> assertTrue(service.open(ReportId.of(999), ReportChannel.CLI, null).isEmpty(),
                            "no report is answered for an unknown id"),
                    () -> assertTrue(readEvents().isEmpty(), "no read event is appended"));
        }
    }

    @Nested
    @DisplayName("The event payloads")
    class EventPayloads {

        @Test
        @DisplayName("names the reports of a report.sent and of a report.read event")
        void carriesTheIds() {
            var project = identifier("project");
            var report = append(ReportKind.PROJECT_RELEASED, ReportFrom.project(project), null);
            var read = journal.markRead(LockDoubles.holdingEverything(), createNiceMock(AuditSink.class),
                    List.of(report.reportId()), ReportChannel.CLI, null).orElseThrow();

            assertAll("the payloads",
                    () -> assertEquals(ReportService.Announcement.SENT_EVENT,
                            ReportService.Announcement.sent(report).event(), "a report event names report.sent"),
                    () -> assertEquals(List.of(report.reportId()), ReportService.Announcement.sent(report).ids(),
                            "the sent payload names the report the journal appended"),
                    () -> assertEquals(ReportService.Announcement.READ_EVENT,
                            ReportService.Announcement.read(read).event(), "a read event names report.read"),
                    () -> assertEquals(List.of(report.reportId()), ReportService.Announcement.read(read).ids(),
                            "the read payload names the reports the act marked"));
        }

        @Test
        @DisplayName("refuses a payload of the other event, and a marking that names no report")
        void refusesTheOtherEvent() {
            var project = identifier("project");
            var report = append(ReportKind.PROJECT_RELEASED, ReportFrom.project(project), null);
            var read = journal.markRead(LockDoubles.holdingEverything(), createNiceMock(AuditSink.class),
                    List.of(report.reportId()), ReportChannel.CLI, null).orElseThrow();

            assertAll("the refusals",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> ReportService.Announcement.sent(read),
                            "a read event has no report.sent payload"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> ReportService.Announcement.read(report),
                            "a report event has no report.read payload"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> service.mark(List.of(), ReportChannel.CLI, null),
                            "a marking names at least one report"));
        }
    }

    @Nested
    @DisplayName("The paged list")
    class PagedList {

        @Test
        @DisplayName("walks every state newest first, one page per cursor")
        void walksTheStatesByCursor() {
            var project = identifier("project");
            var reports = new ArrayList<ReportEvent>();
            for (var index = 0; index < 5; index++) {
                reports.add(append(ReportKind.PROJECT_RELEASED, ReportFrom.project(project), null));
            }
            service.mark(reports.getFirst().reportId(), ReportChannel.CLI, null);

            var first = service.page(null, 2);
            var second = service.page(first.nextCursor(), 2);
            var last = service.page(second.nextCursor(), 2);

            var expected = reports.stream().map(ReportEvent::reportId).toList().reversed();

            assertAll("the pages",
                    () -> assertEquals(2, first.reports().size(), "the first page holds two reports"),
                    () -> assertEquals(1, last.reports().size(), "the last page holds the remaining report"),
                    () -> assertNull(last.nextCursor(), "the last page names no further cursor"),
                    () -> assertEquals(expected, List.of(first, second, last).stream()
                                    .flatMap(page -> page.reports().stream())
                                    .map(ReportLinks::reportId).toList(),
                            "the pages hold every report once, newest first"),
                    () -> assertEquals(4, first.unreadCount(), "the page reports the unread count"));
        }

        @Test
        @DisplayName("refuses a cursor the journal does not hold and a limit outside the page bounds")
        void refusesAnInvalidPage() {
            assertAll("an invalid page",
                    () -> assertThrows(IllegalArgumentException.class, () -> service.page("rep-9999", 10),
                            "a cursor the journal does not hold is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> service.page(null, 0),
                            "a page of no report is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> service.page(null, ReportService.MAX_PAGE_SIZE + 1),
                            "a page above the bound is refused"));
        }
    }

    /**
     * One plan's reports of the list.
     *
     * @param list   the list
     * @param planId the plan
     * @return the reports of the plan's group, empty when the list holds none
     */
    private static List<ReportLinks> planReports(ReportList list, String planId) {
        return list.projects().stream().flatMap(project -> project.epics().stream())
                .flatMap(epic -> epic.plans().stream())
                .filter(plan -> planId.equals(plan.planId()))
                .findFirst().orElse(new ReportList.PlanReports(planId, List.of())).reports();
    }

    /**
     * One epic's reports of the list.
     *
     * @param list   the list
     * @param epicId the epic
     * @return the reports of the epic's group, empty when the list holds none
     */
    private static List<ReportLinks> epicReports(ReportList list, String epicId) {
        return list.projects().stream().flatMap(project -> project.epics().stream())
                .filter(epic -> epicId.equals(epic.epicId()))
                .findFirst().map(ReportList.EpicReports::plans)
                .orElse(List.of()).stream()
                .flatMap(plan -> plan.reports().stream()).toList();
    }

    /**
     * One project's epics of the list.
     *
     * @param list      the list
     * @param projectId the project
     * @return the epics of the project's group, empty when the list holds none
     */
    private static List<ReportList.EpicReports> projectEpics(ReportList list, String projectId) {
        return list.projects().stream().filter(project -> projectId.equals(project.projectId()))
                .findFirst().map(ReportList.ProjectReports::epics).orElse(List.of());
    }

    /**
     * @param list     the list
     * @param reportId the report
     * @return the report's representation
     */
    private static ReportLinks reportOf(ReportList list, ReportId reportId) {
        return list.reports().stream().filter(entry -> entry.reportId().equals(reportId))
                .findFirst().orElseThrow();
    }

    /**
     * @param kind   the kind of the report
     * @param from   where the report came from
     * @param detail the local-API path of its detail, or {@code null}
     * @return the report the journal appended
     */
    private ReportEvent append(ReportKind kind, ReportFrom from, String detail) {
        return journal.append(LockDoubles.holdingEverything(), createNiceMock(AuditSink.class), kind, from, Map.of(),
                Map.of(), detail);
    }

    /**
     * @param kind   the kind of the report
     * @param from   where the report came from
     * @param detail the local-API path of its detail, or {@code null}
     * @return the report the journal appended with the later clock
     */
    private ReportEvent appendLately(ReportKind kind, ReportFrom from, String detail) {
        return new ReportJournal(base, Clock.fixed(LATER, ZoneOffset.UTC)).append(LockDoubles.holdingEverything(),
                createNiceMock(AuditSink.class), kind, from, Map.of(), Map.of(), detail);
    }

    /** @return the read events the journal holds, in their order */
    private List<ReportEvent> readEvents() {
        var file = journal.file();
        var events = new ArrayList<ReportEvent>();
        if (!Files.isRegularFile(file)) {
            return List.of();
        }
        try {
            for (var line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (!line.isBlank()) {
                    var event = ReportEventCodec.read(file, line.getBytes(StandardCharsets.UTF_8));
                    if (event.event() == ReportEvent.Event.READ) {
                        events.add(event);
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("The journal cannot be read: " + file, e);
        }
        return events;
    }

    /**
     * Writes the tombstone of a deleted plan, in the store layout {@code archive/<plan_id>/deleted.json} and with the
     * members the specification names.
     *
     * @param planId    the plan
     * @param deletedAt the instant the cleanup deleted it
     */
    private void writeTombstone(String planId, Instant deletedAt) throws IOException {
        writeTombstone(store.directory(ProjectStore.Directory.ARCHIVE).resolve(planId), planId, deletedAt);
    }

    /**
     * Writes one plan tombstone with the members the specification names.
     *
     * @param directory the entry the tombstone lies in
     * @param id        the id the tombstone names
     * @param deletedAt the instant the cleanup deleted the entry
     */
    private static void writeTombstone(Path directory, String id, Instant deletedAt) throws IOException {
        Files.createDirectories(directory);
        var tombstone = ArchiveTombstone.write(
                ArchiveTombstone.plan(id, "t", "merged", FIRST, deletedAt, "cln-0001"));
        Files.writeString(directory.resolve(ReportLinks.TOMBSTONE), new String(tombstone, StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
    }

    /**
     * Writes one epic tombstone with the members the specification names.
     *
     * @param directory the entry the tombstone lies in
     * @param id        the id the tombstone names
     * @param deletedAt the instant the cleanup deleted the entry
     */
    private static void writeEpicTombstone(Path directory, String id, Instant deletedAt) throws IOException {
        Files.createDirectories(directory);
        var tombstone = ArchiveTombstone.write(
                ArchiveTombstone.epic(id, "t", "completed", FIRST, deletedAt, "cln-0001"));
        Files.writeString(directory.resolve(ReportLinks.TOMBSTONE), new String(tombstone, StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
    }

    /** @return where the projects of the machine are: this one project */
    private ReportLinks.Projects projects() {
        return projectId -> store.projectId().equals(projectId) ? Optional.of(store) : Optional.empty();
    }

    /** @return a lock manager whose transactions hold every key */
    private static LockManager locks() {
        return LockDoubles::holdingEverything;
    }

    /** @return an identifier of the store's grammar, generated */
    private static String identifier(String prefix) {
        return prefix + "-" + Generators.letterStrings(4, 10).next().toLowerCase(Locale.ROOT);
    }
}
