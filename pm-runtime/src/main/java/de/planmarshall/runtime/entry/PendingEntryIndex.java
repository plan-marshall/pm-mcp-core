/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.entry;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import de.planmarshall.api.event.EventScopeKind;
import de.planmarshall.core.spi.PendingEntryReader.EntryRead;
import de.planmarshall.core.spi.PendingEntryReader.ReadRequest;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.runtime.start.EnrolledProjects;
import de.planmarshall.runtime.web.ScopeEvent;

/**
 * The entries of the enrolled projects, addressed like plans and epics (Runtime Model § Events per Scope; State
 * Catalogue § Starting from the Clients): an entry is created under its project with the kind {@code plan} or
 * {@code epic}, is listed under that project alone, and is addressed at the top level by its id, with its events at
 * its own address.
 * <p>
 * An entry lives in the workspace of one project, so a listing of a project reads that workspace and no other, and an
 * id of another project's entry is not there. The top-level address names no project: the index looks the id up in the
 * workspace of every enrolled project and answers the one that holds it. The store draws an id that is free in its own
 * project only, so two projects can hold one id; such an id is answered {@link Ambiguous} and never resolved to one of
 * them by an order. Every read is lock-free, as the reader's is ({@link PendingEntryDirectoryReader}).
 *
 * @since 0.1
 */
public final class PendingEntryIndex {

    private static final String ENTRY_ID = "entryId";
    private static final String PROJECT_ID = "projectId";

    private final Path base;
    private final EnrolledProjects projects;

    /**
     * @param base     the base directory of the runtime
     * @param projects the enrolled projects
     */
    public PendingEntryIndex(Path base, EnrolledProjects projects) {
        this.base = Objects.requireNonNull(base, "base");
        this.projects = Objects.requireNonNull(projects, "projects");
    }

    /**
     * One entry of a project's listing.
     *
     * @param entryId the entry
     * @param read    the entry as its reader answers it: live with its kind, or unreadable with the reason
     * @since 0.1
     */
    public record Listed(EntryId entryId, EntryRead read) {

        /** @throws NullPointerException if a component is {@code null} */
        public Listed {
            Objects.requireNonNull(entryId, ENTRY_ID);
            Objects.requireNonNull(read, "read");
        }
    }

    /**
     * The answer of a top-level lookup.
     *
     * @since 0.1
     */
    public sealed interface Located permits Found, Absent, Ambiguous {
    }

    /**
     * One enrolled project holds the entry.
     *
     * @param projectId the project
     * @param entryId   the entry
     * @param read      the entry as its reader answers it: live with its kind, or unreadable with the reason
     * @since 0.1
     */
    public record Found(String projectId, EntryId entryId, EntryRead read) implements Located {

        /** @throws NullPointerException if a component is {@code null} */
        public Found {
            Objects.requireNonNull(projectId, PROJECT_ID);
            Objects.requireNonNull(entryId, ENTRY_ID);
            Objects.requireNonNull(read, "read");
        }

        /** @return the scope of the entry's events, its own address: the kind {@code entry}, its id, its project */
        public ScopeEvent.Scope eventScope() {
            return new ScopeEvent.Scope(EventScopeKind.ENTRY.wire(), entryId.value(), projectId);
        }
    }

    /**
     * No enrolled project holds the entry.
     *
     * @since 0.1
     */
    public record Absent() implements Located {
    }

    /**
     * More than one enrolled project holds an entry of that id.
     *
     * @param projectIds the projects, in the order of their ids
     * @since 0.1
     */
    public record Ambiguous(List<String> projectIds) implements Located {

        /** @throws NullPointerException if the projects are {@code null} */
        public Ambiguous {
            projectIds = List.copyOf(Objects.requireNonNull(projectIds, "projectIds"));
        }
    }

    /**
     * Lists the entries of one project: those of its workspace, and no entry of another project.
     *
     * @param projectId the project
     * @return the entries of the project in the order of their ids, each live with its kind or unreadable
     * @throws IllegalArgumentException if the project id is no identifier
     */
    public List<Listed> entries(String projectId) {
        Objects.requireNonNull(projectId, PROJECT_ID);
        var reader = new PendingEntryDirectoryReader(base, projectId);
        var listed = new ArrayList<Listed>();
        for (var entryId : new PendingEntryStore(JournalScope.workspace(base, projectId)).entryIds()) {
            var read = reader.read(new ReadRequest(entryId));
            if (!(read instanceof EntryRead.Deleted)) {
                listed.add(new Listed(entryId, read));
            }
        }
        return List.copyOf(listed);
    }

    /**
     * Resolves an entry under one project, the project-scoped address.
     *
     * @param projectId the project
     * @param entryId   the entry
     * @return the entry as its reader answers it; deleted for an id the project does not hold, another project's
     *         entry among them
     * @throws IllegalArgumentException if the project id is no identifier
     */
    public EntryRead resolve(String projectId, EntryId entryId) {
        Objects.requireNonNull(projectId, PROJECT_ID);
        Objects.requireNonNull(entryId, ENTRY_ID);
        return new PendingEntryDirectoryReader(base, projectId).read(new ReadRequest(entryId));
    }

    /**
     * Looks an entry up by its id alone, the top-level address.
     *
     * @param entryId the entry
     * @return the project that holds the entry with what its reader answers, absent, or ambiguous
     */
    public Located locate(EntryId entryId) {
        Objects.requireNonNull(entryId, ENTRY_ID);
        var holders = new ArrayList<Found>();
        for (var projectId : projects.projectIds().stream().sorted().toList()) {
            var read = resolve(projectId, entryId);
            if (!(read instanceof EntryRead.Deleted)) {
                holders.add(new Found(projectId, entryId, read));
            }
        }
        if (holders.isEmpty()) {
            return new Absent();
        }
        if (holders.size() > 1) {
            return new Ambiguous(holders.stream().map(Found::projectId).toList());
        }
        return holders.getFirst();
    }
}
