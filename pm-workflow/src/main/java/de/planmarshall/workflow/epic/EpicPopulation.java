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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

import de.planmarshall.core.store.EpicQueueRow;

/**
 * The population the staging check compares a candidate against: the epic whose queue is written and the rows the caller
 * read from that epic's store, every row carrying the epic of the queue file it came from (Model Work § Staging-Time
 * Surface Disjointness, item 2; ADR workflow-epic/004).
 * <p>
 * The check enforces disjointness within one epic, so the population names that epic and {@link #of} attributes every
 * row the caller read to it. {@link EpicQueueRow} carries no epic id of its own, so the attribution is the population's:
 * a {@link Member} can name another epic, and the check refuses such a row {@code foreign_population_row} instead of
 * comparing it. {@link #rows()} answers the rows of the population's own epic — terminal rows included, because a check
 * builds its prerequisite graph from all of them — and {@link #foreignMembers()} the ones it refuses. The live filter is
 * the check's, not the population's: a terminal row orders a chain without being compared.
 *
 * @param epicId  the epic the candidate is staged into, in the epic-id grammar of the epic header
 * @param members the rows the caller read, each with the epic of the queue file it came from
 * @since 0.1
 */
public record EpicPopulation(String epicId, List<Member> members) {

    /** The grammar of an epic id, the epic header schema's pattern. */
    static final Pattern EPIC_ID = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the epic id is outside the epic-id grammar
     */
    public EpicPopulation {
        Objects.requireNonNull(epicId, "epicId");
        if (!EPIC_ID.matcher(epicId).matches()) {
            throw new IllegalArgumentException("'epic_id' is not an identifier: " + epicId);
        }
        members = List.copyOf(Objects.requireNonNull(members, "members"));
    }

    /**
     * @param epicId the epic whose queue the caller read
     * @param rows   the rows the caller read from that epic's queue
     * @return the population, every row attributed to the epic it was read from
     * @throws NullPointerException     if a value is {@code null}
     * @throws IllegalArgumentException if the epic id is outside the epic-id grammar
     */
    public static EpicPopulation of(String epicId, List<EpicQueueRow> rows) {
        Objects.requireNonNull(rows, "rows");
        var members = new ArrayList<Member>();
        for (var row : rows) {
            members.add(new Member(epicId, row));
        }
        return new EpicPopulation(epicId, members);
    }

    /** @return the rows attributed to this population's epic, in the order they were handed in */
    public List<EpicQueueRow> rows() {
        var rows = new ArrayList<EpicQueueRow>();
        for (var member : members) {
            if (member.epicId().equals(epicId)) {
                rows.add(member.row());
            }
        }
        return List.copyOf(rows);
    }

    /** @return the members attributed to another epic, in the order they were handed in */
    public List<Member> foreignMembers() {
        var foreign = new ArrayList<Member>();
        for (var member : members) {
            if (!member.epicId().equals(epicId)) {
                foreign.add(member);
            }
        }
        return List.copyOf(foreign);
    }

    /**
     * One row of a population with the epic of the queue file it was read from.
     *
     * @param epicId the epic whose queue file holds the row
     * @param row    the row
     */
    public record Member(String epicId, EpicQueueRow row) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the epic id is outside the epic-id grammar
         */
        public Member {
            Objects.requireNonNull(epicId, "epicId");
            if (!EPIC_ID.matcher(epicId).matches()) {
                throw new IllegalArgumentException("'epic_id' is not an identifier: " + epicId);
            }
            Objects.requireNonNull(row, "row");
        }
    }
}
