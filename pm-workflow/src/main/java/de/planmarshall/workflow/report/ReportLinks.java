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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;

import com.fasterxml.jackson.core.JsonToken;
import de.planmarshall.core.store.PlanLocation;
import de.planmarshall.core.store.ReportId;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.StrictJson;
import de.planmarshall.workflow.engine.EntityAddress;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The representation of one report as the operator's clients read it: the report the journal folded, the addresses of
 * its project, its epic and its plan as {@link EntityAddress} values, and whether its subject still exists (PM-WF-21,
 * Runtime &amp; Interaction Model § Reports to the Operator).
 * <p>
 * The addresses are derived from the report's origin ({@link ReportJournal.Report#from()}): a project is addressed in
 * the workspace scope, an epic in its epic scope and a plan in its plan scope, each with the id as the entity. An
 * address the report carries no id for is {@code null}, so a report of the machine carries none.
 * <p>
 * A report whose subject the cleanup deleted resolves to {@link State#DELETED} with the instant the cleanup recorded in
 * the tombstone, never to a missing report: the report stays readable and its detail leads nowhere.
 *
 * @param report    the report the journal folded
 * @param project   the address of the report's project; {@code null} for a report of the machine itself
 * @param epic      the address of the report's epic; {@code null} unless the report is an epic's
 * @param plan      the address of the report's plan; {@code null} unless the report is a plan's
 * @param state     whether the subject of the report still exists
 * @param deletedAt the instant the subject was deleted; {@code null} unless the state is {@link State#DELETED}
 * @since 0.1
 */
@Builder
public record ReportLinks(ReportJournal.Report report, @Nullable EntityAddress project, @Nullable EntityAddress epic,
@Nullable EntityAddress plan, State state, @Nullable Instant deletedAt) {

    /** The tombstone the cleanup leaves in an archived plan's directory. */
    static final String TOMBSTONE = "deleted.json";

    /** The tombstone member carrying the instant the cleanup deleted the plan. */
    static final String MEMBER_DELETED_AT = "deleted_at";

    /** The format version of every tombstone. */
    private static final int TOMBSTONE_FORMAT_VERSION = 1;

    /**
     * @throws NullPointerException     if the report or the state is {@code null}
     * @throws IllegalArgumentException if the state and the deletion instant disagree: a present report carries none,
     *                                  a deleted one carries the instant of its tombstone
     */
    public ReportLinks {
        Objects.requireNonNull(report, "report");
        Objects.requireNonNull(state, "state");
        if ((state == State.PRESENT) == (deletedAt != null)) {
            throw new IllegalArgumentException("A present report carries no deletion instant and a deleted one does");
        }
    }

    /**
     * What the cleanup did to the subject of a report.
     *
     * @since 0.1
     */
    public enum State {
        /** The subject exists: it is live or archived. */
        PRESENT("present"),
        /** The cleanup deleted the subject; only its tombstone remains. */
        DELETED("deleted");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the state in a view */
        public String wireName() {
            return wireName;
        }
    }

    /** @return the identity of the report */
    public ReportId reportId() {
        return report.reportId();
    }

    /** @return the local-API path of the report's detail; empty when the kind of the report carries no detail */
    public Optional<String> detail() {
        return Optional.ofNullable(report.detail());
    }

    /**
     * Resolves one folded report against the plans of a project.
     *
     * @param report    the report
     * @param locations where the plans of the project are located
     * @param epics     the project's epic root {@code epics/}, whose entries the cleanup deletes likewise
     * @return the representation of the report
     * @throws UncheckedIOException  if the tombstone of a deleted subject cannot be read
     * @throws de.planmarshall.core.store.StoreRefusal if a tombstone is no tombstone of the current format version
     */
    public static ReportLinks of(ReportJournal.Report report, PlanLocation locations, Path epics) {
        Objects.requireNonNull(report, "report");
        Objects.requireNonNull(locations, "locations");
        Objects.requireNonNull(epics, "epics");
        var from = report.from();
        var project = from.projectId() == null ? null : EntityAddress.workspace(from.projectId());
        var epic = from.epicId() == null ? null : EntityAddress.epic(from.epicId(), from.epicId());
        var plan = from.planId() == null ? null : EntityAddress.plan(Objects.requireNonNull(from.planId()), from.planId());
        if (from.planId() != null
                && locations.locate(from.planId()) instanceof PlanLocation.Deleted(Path tombstone)) {
            return new ReportLinks(report, project, epic, plan, State.DELETED, deletedAt(tombstone));
        }
        if (from.epicId() != null) {
            var tombstone = epics.resolve(from.epicId()).resolve(TOMBSTONE);
            if (Files.isRegularFile(tombstone)) {
                return new ReportLinks(report, project, epic, plan, State.DELETED, deletedAt(tombstone));
            }
        }
        return new ReportLinks(report, project, epic, plan, State.PRESENT, null);
    }

    /**
     * @param tombstone the tombstone {@code archive/<plan_id>/deleted.json} of a deleted plan
     * @return the instant the cleanup deleted the plan
     * @throws UncheckedIOException  if the tombstone cannot be read
     * @throws de.planmarshall.core.store.StoreRefusal if the tombstone is not a tombstone of the current format version
     */
    @SuppressWarnings("java:S2637") // the parser is the one StrictJson.read opens; nothing in this reader is null
    static Instant deletedAt(Path tombstone) {
        Objects.requireNonNull(tombstone, "tombstone");
        return StrictJson.read(tombstone, bytes(tombstone), TOMBSTONE_FORMAT_VERSION, parser -> {
            var seen = new HashSet<String>();
            @Nullable Instant deletedAt = null;
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = StrictJson.nextField(parser, seen);
                if (MEMBER_DELETED_AT.equals(field)) {
                    deletedAt = Instant.parse(StrictJson.string(parser, field));
                } else {
                    parser.skipChildren();
                }
            }
            if (deletedAt == null) {
                throw StrictJson.unreadable("the tombstone names no '" + MEMBER_DELETED_AT + "'");
            }
            return deletedAt;
        });
    }

    /** @return the document's bytes, as the codec reads them */
    private static byte[] bytes(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new UncheckedIOException("The tombstone cannot be read: " + file, e);
        }
    }
}
