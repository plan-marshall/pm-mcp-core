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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.FixBalance;
import de.planmarshall.core.store.MetricsCodec;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.PlanHistory;
import de.planmarshall.core.store.PlanHistoryCodec;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.PlanLocation;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.workflow.finalize.ChangeMap;
import de.planmarshall.workflow.finalize.OwnCallsSection;
import de.planmarshall.workflow.plan.PlanTime;
import de.planmarshall.workflow.plan.TimeGroup;

/**
 * The completion report of an ended plan (PM-WF-13, Runtime &amp; Interaction Model § Completion Report): a view built
 * read-only from the plan's archive entry and from its records, read by path.
 * <p>
 * The plan is located through {@link PlanLocation#locate(String)}, so a live plan, an archived plan and a plan the
 * cleanup deleted are answered by their own records: an ended plan yields the same report whether it is still live or
 * archived, a plan that has not ended is refused with its state, and a deleted plan answers its tombstone. The value
 * is one of {@link Built}, {@link NotEnded}, {@link DeletedReport} and {@link Refused}.
 * <p>
 * The report reads the plan's status, its history and its metrics rows itself. The sections whose records belong
 * to other owners — the deliverables done, the pull request with the size of its change, the re-planning records, the
 * decisions taken, the writers' own calls apart from them, and the change map — are read through the ports of
 * {@link CompletionSections}, and a section whose port is not wired is reported as not built, never as an empty
 * section. The same holds for the fix balance per remediation round and for where the plan's time went, with the pause
 * it was held as one of its groups: they are reported as not built while nothing stands behind them, never as zero.
 *
 * @since 0.1
 */
public sealed interface PlanCompletionReport
        permits PlanCompletionReport.Built, PlanCompletionReport.NotEnded, PlanCompletionReport.DeletedReport,
        PlanCompletionReport.Refused {

    /** The status of a scope within its directory. */
    String STATUS = "mcp/status.json";

    /** The text a section carries while no reader stands behind its port. */
    String NOT_WIRED = "no reader stands behind the section's port";

    /** The text the time and the pause carry while the plan's metrics store holds no {@code wait} row. */
    String NO_WAIT_ROW = "the plan's metrics store holds no wait row";

    /**
     * Reads the completion report of one plan.
     *
     * @param planId    the plan
     * @param locations where the plans of the project are located
     * @param sections  the ports of the sections this package does not read itself
     * @param sources   the records of the plan's time that do not lie in its directory
     * @return the report, the refusal, or the tombstone of a deleted plan
     * @throws UncheckedIOException  if a record of the plan cannot be read
     * @throws de.planmarshall.core.store.StoreRefusal if a record is no record of the current format version
     */
    static PlanCompletionReport read(String planId, PlanLocation locations, CompletionSections sections,
            TimeSources sources) {
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(locations, "locations");
        Objects.requireNonNull(sections, "sections");
        Objects.requireNonNull(sources, "sources");
        return switch (locations.locate(planId)) {
            case PlanLocation.Live(Path directory) -> build(planId, directory, sections, sources);
            case PlanLocation.Archived(Path directory) -> build(planId, directory, sections, sources);
            case PlanLocation.Deleted(Path tombstone) -> new DeletedReport(ReportLinks.deletedAt(tombstone));
            case PlanLocation.Absent(), PlanLocation.EpicLive _, PlanLocation.EpicArchived _,
                    PlanLocation.EpicDeleted _ -> new Refused(Refusal.ABSENT, null);
            case PlanLocation.Unreadable(StoreRefusal refusal) -> new Refused(Refusal.UNREADABLE,
                    refusal.file().toString());
            case PlanLocation.EpicUnreadable(StoreRefusal refusal) -> new Refused(Refusal.UNREADABLE,
                    refusal.file().toString());
            case PlanLocation.Fault(Path live, Path archived) -> new Refused(Refusal.FAULT,
                    live + " and " + archived);
        };
    }

    /**
     * @param planDirectory the plan's directory, live or archived
     * @return the report, or the refusal of a plan that has not ended
     */
    private static PlanCompletionReport build(String planId, Path planDirectory, CompletionSections sections,
            TimeSources sources) {
        var status = status(planDirectory);
        if (status.isEmpty()) {
            return new Refused(Refusal.UNREADABLE, planDirectory.resolve(STATUS).toString());
        }
        var ended = status.get();
        var history = history(planDirectory);
        if (!ended(ended)) {
            return new NotEnded(ended.phase(), ended.state());
        }
        var metrics = metrics(planDirectory);
        var time = PlanTime.of(PlanTime.Inputs.builder()
                .status(ended)
                .history(history)
                .waitRows(metrics.waitRows())
                .queueTasks(sources.queueTasks().apply(planId))
                .sleepSpans(sources.sleepSpans())
                .holds(List.of())
                .stateWaits(sources.stateWaits().apply(planDirectory))
                .awaitedReviewers(List.of())
                .asOf(ended.phaseEnteredAt())
                .build());
        var wallTime = time.span().total();
        var measured = metrics.waitRows().isEmpty() ? Optional.<PlanTime>empty() : Optional.of(time);
        return Built.builder()
                .planId(planId)
                .outcome(outcome(ended, history))
                .deliverables(section(sections.readDeliverables(planDirectory).orElse(null)))
                .pullRequest(section(sections.readPullRequest(planDirectory).orElse(null)))
                .replanning(section(sections.readReplanning(planDirectory).orElse(null)))
                .decisions(section(sections.readDecisions(planDirectory).orElse(null)))
                .ownCalls(section(sections.readOwnCalls(planDirectory).orElse(null)))
                .changeMap(section(sections.readChangeMap(planDirectory).orElse(null)))
                .duration(wallTime)
                .time(section(measured.orElse(null), NO_WAIT_ROW))
                .pause(section(measured.map(answer -> answer.split().time(TimeGroup.PAUSED)).orElse(null),
                        NO_WAIT_ROW))
                .fixBalance(section(sections.readFixBalance(planDirectory).orElse(null)))
                .tokens(CompletionTokens.of(planId, metrics.taskRows(), wallTime))
                .build();
    }

    /**
     * @param status the plan's status
     * @return whether the plan ended: a terminal phase and a recorded outcome (Store Schemas § Workflow State Store
     *         requires the outcome once the phase is terminal), whether or not it is one of the eight this package names
     */
    private static boolean ended(WorkflowStatus status) {
        return WorkflowStatus.TERMINAL_PHASES.contains(status.phase()) && status.outcome() != null;
    }

    /**
     * The plan's outcome is the one its status records — the transition outcomes a {@code left} line states are other
     * values — and its reason is the one the history states for that outcome.
     *
     * @param status  the plan's status
     * @param history the plan's history, oldest line first
     * @return the plan's outcome with its reason; the reason is the one of the last {@code left} line that states the
     *         outcome, and {@code null} where the history states none
     */
    private static Outcome outcome(WorkflowStatus status, List<PlanHistoryLine> history) {
        var recorded = status.outcome();
        var value = recorded == null ? null : Outcome.Value.of(recorded.wireName()).orElse(null);
        return new Outcome(value, value == null ? null : reasonFor(history, value.wireName()));
    }

    /**
     * @param history the plan's history, oldest line first
     * @param outcome the wire name of the plan's outcome
     * @return the reason the history states for that outcome on its last {@code left} line; {@code null} where it
     *         states none
     */
    private static @Nullable String reasonFor(List<PlanHistoryLine> history, String outcome) {
        for (var index = history.size() - 1; index >= 0; index--) {
            var line = history.get(index);
            if (line.event() == PlanHistoryLine.Event.LEFT && outcome.equals(line.outcome())) {
                return line.reason();
            }
        }
        return null;
    }

    /**
     * @param planDirectory the plan's directory, live or archived
     * @return the plan's status; empty when the directory holds none
     */
    private static Optional<WorkflowStatus> status(Path planDirectory) {
        var file = planDirectory.resolve(STATUS);
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        return Optional.of(WorkflowStatusCodec.read(file, bytes(file)));
    }

    /**
     * @param planDirectory the plan's directory, live or archived
     * @return the plan's history, oldest line first; empty when the plan wrote none
     */
    private static List<PlanHistoryLine> history(Path planDirectory) {
        var file = planDirectory.resolve(PlanHistory.FILE_NAME);
        if (!Files.isRegularFile(file)) {
            return List.of();
        }
        var lines = new ArrayList<PlanHistoryLine>();
        for (var line : text(file).split("\\R")) {
            if (!line.isBlank()) {
                lines.add(PlanHistoryCodec.read(file, line.getBytes(StandardCharsets.UTF_8)));
            }
        }
        return lines;
    }

    /**
     * @param planDirectory the plan's directory, live or archived
     * @return the plan's metrics document; the empty document when the plan has no metrics store
     */
    private static MetricsCodec.Document metrics(Path planDirectory) {
        var file = planDirectory.resolve(MetricsStore.FILE_NAME);
        if (!Files.isRegularFile(file)) {
            return MetricsCodec.Document.empty();
        }
        return MetricsCodec.read(file, bytes(file));
    }

    /**
     * @param content the content of a section; {@code null} when no reader stands behind its port
     * @return the section
     */
    private static <T> CompletionSection<T> section(@Nullable T content) {
        return section(content, NOT_WIRED);
    }

    /**
     * @param content the content of a section; {@code null} when nothing stands behind it
     * @param missing why a section without content is not built
     * @return the section
     */
    private static <T> CompletionSection<T> section(@Nullable T content, String missing) {
        return content == null ? new CompletionSection.NotBuilt<>(missing) : new CompletionSection.Built<>(content);
    }

    /** @return the document's UTF-8 bytes, as the codecs read them */
    private static byte[] bytes(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException("The record cannot be read: " + file, e);
        }
    }

    /** @return the document as UTF-8 text, line by line */
    private static String text(Path file) {
        return new String(bytes(file), StandardCharsets.UTF_8);
    }

    /**
     * The outcome of an ended plan: the member of its status, with the reason the history states beside it.
     *
     * @param value  the outcome
     * @param reason the reason the plan's history states for the outcome; {@code null} where it states none
     * @since 0.1
     */
    public record Outcome(@Nullable Value value, @Nullable String reason) {

        /**
         * The outcomes a plan can end with (Store Schemas § Workflow State Store, {@code outcome}); the set is closed.
         *
         * @since 0.1
         */
        public enum Value {
            /** The plan's pull request merged. */
            MERGED("merged"),
            /** The plan found nothing to change. */
            NO_CHANGE("no_change"),
            /** The plan handed its pull request back to the operator. */
            HANDED_BACK("handed_back"),
            /** The plan was returned by its review. */
            RETURNED("returned"),
            /** The plan was cancelled. */
            CANCELLED("cancelled"),
            /** The plan was abandoned. */
            ABANDONED("abandoned"),
            /** The plan was released with its project. */
            RELEASED("released"),
            /** The plan was aborted by the resolution of an integrity hold. */
            ABORTED("aborted");

            private final String wireName;

            Value(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in the store */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in the store
             * @return the value of that name; empty when no value has it
             */
            public static Optional<Value> of(String wireName) {
                Objects.requireNonNull(wireName, "wireName");
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }
    }

    /**
     * A section of the report that this package reads itself, or the statement that it could not be built.
     *
     * @param <T> the content the section carries
     * @since 0.1
     */
    @SuppressWarnings("java:S2326") // the parameter is the content, used by every permitted record of the section
    public sealed interface CompletionSection<T> {

        /**
         * The section was built.
         *
         * @param content the content of the section
         * @param <T>     the content the section carries
         * @since 0.1
         */
        record Built<T>(T content) implements CompletionSection<T> {

            /** @throws NullPointerException if the content is {@code null} */
            public Built {
                Objects.requireNonNull(content, "content");
            }
        }

        /**
         * The section was not built, with the reason. It is never an empty section: an empty content is a measurement,
         * a missing reader is no answer.
         *
         * @param reason why the section could not be built
         * @param <T>    the content the section would carry
         * @since 0.1
         */
        record NotBuilt<T>(String reason) implements CompletionSection<T> {

            /** @throws NullPointerException if the reason is {@code null} */
            public NotBuilt {
                Objects.requireNonNull(reason, "reason");
            }
        }
    }

    /**
     * The completion report of a plan that ended.
     *
     * @param planId       the plan
     * @param outcome      the plan's outcome with its reason
     * @param deliverables the deliverables done of the total
     * @param pullRequest  the pull request with the size of its change
     * @param replanning   the re-planning records
     * @param decisions    the decisions taken
     * @param ownCalls     the writers' own calls, shortcuts first; they are no decisions
     * @param changeMap    the change map, in whatever state it was computed with
     * @param duration     the plan's duration, from its creation to the entry of its terminal phase, the end instant
     * @param time         where the plan's time went, without open waits; not built for a plan without a wait row
     * @param pause        the pause the plan was held: the group {@link TimeGroup#PAUSED} of {@code time}
     * @param fixBalance   the balance and the sizes of the plan's fixes, rendered by {@link FixBalanceSection}
     * @param tokens       the tokens section
     * @since 0.1
     */
    @Builder
    record Built(String planId, Outcome outcome, CompletionSection<CompletionSections.Deliverables> deliverables,
    CompletionSection<CompletionSections.PullRequest> pullRequest,
    CompletionSection<List<CompletionSections.Replanning>> replanning,
    CompletionSection<List<CompletionSections.Decision>> decisions,
    CompletionSection<List<OwnCallsSection.Listed>> ownCalls, CompletionSection<ChangeMap> changeMap, Duration duration,
    CompletionSection<PlanTime> time, CompletionSection<Duration> pause,
    CompletionSection<FixBalance> fixBalance, CompletionTokens tokens)
            implements PlanCompletionReport {

        /** @throws NullPointerException if a value is {@code null} */
        public Built {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(deliverables, "deliverables");
            Objects.requireNonNull(pullRequest, "pullRequest");
            Objects.requireNonNull(replanning, "replanning");
            Objects.requireNonNull(decisions, "decisions");
            Objects.requireNonNull(ownCalls, "ownCalls");
            Objects.requireNonNull(changeMap, "changeMap");
            Objects.requireNonNull(duration, "duration");
            Objects.requireNonNull(time, "time");
            Objects.requireNonNull(pause, "pause");
            Objects.requireNonNull(fixBalance, "fixBalance");
            Objects.requireNonNull(tokens, "tokens");
        }
    }

    /**
     * The plan has not ended: its phase and its state answer why there is no completion report.
     *
     * @param phase the phase the plan is in
     * @param state the state the plan is in
     * @since 0.1
     */
    record NotEnded(String phase, String state) implements PlanCompletionReport {

        /** @throws NullPointerException if a value is {@code null} */
        public NotEnded {
            Objects.requireNonNull(phase, "phase");
            Objects.requireNonNull(state, "state");
        }
    }

    /**
     * The plan was deleted by the cleanup: only its tombstone remains, carrying the instant of the deletion.
     *
     * @param deletedAt the instant the cleanup deleted the plan
     * @since 0.1
     */
    record DeletedReport(Instant deletedAt) implements PlanCompletionReport {

        /** @throws NullPointerException if the instant is {@code null} */
        public DeletedReport {
            Objects.requireNonNull(deletedAt, "deletedAt");
        }
    }

    /**
     * The plan cannot be reported: it is absent, its status is unreadable, or it lies under both locations at once.
     *
     * @param reason  why the plan cannot be reported
     * @param detail  the file the refusal names; {@code null} for an absent plan
     * @since 0.1
     */
    record Refused(Refusal reason, @Nullable String detail) implements PlanCompletionReport {

        /** @throws NullPointerException if the reason is {@code null} */
        public Refused {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Why a plan cannot be reported.
     *
     * @since 0.1
     */
    enum Refusal {
        /** The plan is absent: neither live nor archived. */
        ABSENT("absent"),
        /** The plan's status is unreadable. */
        UNREADABLE("unreadable"),
        /** The plan lies under both the live and the archive location: a fault. */
        FAULT("fault");

        private final String wireName;

        Refusal(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the reason in a view */
        public String wireName() {
            return wireName;
        }
    }
}
