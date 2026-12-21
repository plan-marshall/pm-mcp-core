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


import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonToken;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.PlanLocation;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ReportId;
import de.planmarshall.core.store.ReportJournal;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StrictJson;
import de.planmarshall.workflow.engine.EntityAddress;

/**
 * The representation of one report as the operator's clients read it: the report the journal folded, the addresses of
 * its project, its epic and its plan as {@link EntityAddress} values, and whether its subject still exists (PM-WF-21,
 * Runtime &amp; Interaction Model § Reports to the Operator).
 * <p>
 * The addresses are derived from the report's origin ({@link ReportJournal.Report#from()}): a project is addressed in
 * the workspace scope, an epic in its epic scope and a plan in its plan scope, each with the id as the entity. An
 * address the report carries no id for is {@code null}, so a report of the machine carries none.
 * <p>
 * The journal is the machine's, so its reports come from every project: each subject is resolved in its OWN project's
 * store, which {@link Projects} supplies. A report whose plan or epic the cleanup deleted resolves to
 * {@link State#DELETED} with the instant the tombstone records — {@code archive/<plan_id>/deleted.json} or
 * {@code epics/<epic_id>/deleted.json} — and never to a missing report: the report stays readable and its detail leads
 * nowhere. A subject of a project that is not enrolled here is shown as present, because nothing can be established
 * about it.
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

    /** The tombstone the cleanup leaves in an archived plan's or epic's directory. */
    static final String TOMBSTONE = "deleted.json";

    /** The tombstone member carrying the instant the cleanup deleted the entry. */
    static final String MEMBER_DELETED_AT = "deleted_at";

    /** The format version a plan's and an epic's tombstone declares. */
    private static final int TOMBSTONE_FORMAT_VERSION = 1;

    /** The parser of the tombstones. */
    private static final JsonFactory JSON = new JsonFactory();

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
        /** The subject exists: it is live or archived, or its project is not enrolled here. */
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

    /**
     * Where the projects of this machine are, so that a report's subject is resolved in its own project.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface Projects {

        /**
         * @param projectId the project a report came from
         * @return the store of that project; empty when the project is not enrolled in this machine
         */
        Optional<ProjectStore> store(String projectId);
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
     * Resolves one folded report against the journals of the machine.
     *
     * @param report   the report
     * @param projects where the projects of the machine are
     * @return the representation of the report
     * @throws UncheckedIOException  if the tombstone of a deleted subject cannot be read
     * @throws StoreRefusal          if a tombstone is no tombstone of the current format version
     */
    public static ReportLinks of(ReportJournal.Report report, Projects projects) {
        Objects.requireNonNull(report, "report");
        Objects.requireNonNull(projects, "projects");
        var from = report.from();
        var project = from.projectId() == null ? null : EntityAddress.workspace(from.projectId());
        var epic = from.epicId() == null ? null : EntityAddress.epic(from.epicId(), from.epicId());
        var plan = from.planId() == null ? null : EntityAddress.plan(from.planId(), from.planId());
        var store = from.projectId() == null ? Optional.<ProjectStore>empty() : projects.store(from.projectId());
        if (from.planId() != null && store.isPresent()
                && (new PlanLocation(store.get()).locate(from.planId()) instanceof PlanLocation.Deleted(Path tomb))) {
            return new ReportLinks(report, project, epic, plan, State.DELETED, deletedAt(tomb));
        }
        if (from.epicId() != null && store.isPresent()) {
            var tombstone = store.get().directory(ProjectStore.Directory.EPICS).resolve(from.epicId())
                    .resolve(TOMBSTONE);
            if (Files.isRegularFile(tombstone)) {
                return new ReportLinks(report, project, epic, plan, State.DELETED, deletedAt(tombstone));
            }
        }
        return new ReportLinks(report, project, epic, plan, State.PRESENT, null);
    }

    /**
     * Reads the instant of a tombstone. Both a plan's and an epic's tombstone carry {@code format_version}; a document
     * without it is still read for the earlier epic tombstones that predate the schema.
     *
     * @param tombstone the tombstone {@code deleted.json} of a deleted plan or epic
     * @return the instant the cleanup deleted the entry
     * @throws UncheckedIOException  if the tombstone cannot be read
     * @throws StoreRefusal          if the tombstone is unreadable, has another format version, or names no instant
     */
    static Instant deletedAt(Path tombstone) {
        Objects.requireNonNull(tombstone, "tombstone");
        byte[] document;
        try {
            document = Files.readAllBytes(tombstone);
        } catch (IOException e) {
            throw new UncheckedIOException("The tombstone cannot be read: " + tombstone, e);
        }
        try (var parser = JSON.createParser(document)) {
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                throw StrictJson.unreadable("the tombstone is not a JSON object");
            }
            var seen = new HashSet<String>();
            @Nullable Instant deletedAt = null;
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                var field = StrictJson.nextField(parser, seen);
                if (MEMBER_DELETED_AT.equals(field)) {
                    deletedAt = StrictJson.instant(parser, field);
                } else if (StrictJson.FIELD_FORMAT_VERSION.equals(field)) {
                    requireCurrent(StrictJson.integer(parser, field));
                } else {
                    parser.skipChildren();
                }
            }
            if (parser.currentToken() != JsonToken.END_OBJECT) {
                throw StrictJson.unreadable("the tombstone does not close");
            }
            if (deletedAt == null) {
                throw StrictJson.unreadable("the tombstone names no '" + MEMBER_DELETED_AT + "'");
            }
            return deletedAt;
        } catch (StrictJson.Malformed e) {
            throw StoreRefusal.unreadable(tombstone, TOMBSTONE_FORMAT_VERSION, e.getMessage(), e);
        } catch (IOException e) {
            throw StoreRefusal.unreadable(tombstone, TOMBSTONE_FORMAT_VERSION, "the tombstone does not parse", e);
        }
    }

    /**
     * @param formatVersion the format version a tombstone declares
     * @throws StrictJson.Malformed if it is not the current one
     */
    private static void requireCurrent(long formatVersion) {
        if (formatVersion != TOMBSTONE_FORMAT_VERSION) {
            throw StrictJson.unreadable("the tombstone declares the format version " + formatVersion);
        }
    }
}
