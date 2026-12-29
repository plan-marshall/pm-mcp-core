/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.ProjectStore;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;

/**
 * Whether a report of an end is still the proof that the end was reported (Timeouts &amp; Budgets § One Cleanup).
 * <p>
 * A repeated end asks the report journal alone whether it was reported, and the daemon repeats the end of every ended
 * epic at each start. So a read {@code epic.ended} or {@code plan.ended} is never due while the store its end can be
 * repeated from still stands: the machine store {@code epics/<epic_id>/} of the epic, the live store
 * {@code plans/<plan_id>/} or the archive entry {@code archive/<plan_id>/} of the plan. Once that store is gone, or
 * the cleanup has replaced it by its tombstone, no repeat finds the end, and the report goes with the next cleanup.
 * A store that cannot be looked at keeps the report: that it is gone is not shown.
 *
 * @since 0.1
 */
@UtilityClass
final class EndReportProof {

    /**
     * @param base the base directory of the runtime
     * @param kind the kind of the report
     * @param from where the report came from
     * @return whether the report is one of an end whose store still stands or cannot be looked at; {@code false} for
     *         a report of another kind and for one that names no epic and no plan, which no repeat asks for
     * @throws NullPointerException if an argument is {@code null}
     */
    static boolean stands(Path base, ReportKind kind, ReportFrom from) {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(from, "from");
        var projectId = from.projectId();
        if (projectId == null) {
            return false;
        }
        var epicId = from.epicId();
        if (kind == ReportKind.EPIC_ENDED && epicId != null) {
            return holdsAStore(new ProjectStore(base, projectId).directory(ProjectStore.Directory.EPICS)
                    .resolve(epicId));
        }
        var planId = from.planId();
        if (kind == ReportKind.PLAN_ENDED && planId != null) {
            return !Files.notExists(JournalScope.plan(base, projectId, planId).pathBase(), LinkOption.NOFOLLOW_LINKS)
                    || holdsAStore(new ProjectStore(base, projectId).directory(ProjectStore.Directory.ARCHIVE)
                    .resolve(planId));
        }
        return false;
    }

    /**
     * Whether the directory is there with anything but its tombstone alone, or cannot be listed. A deletion takes the
     * status last, behind the tombstone, so a directory it stopped in still holds the status, and the report is kept
     * until the cleanup has finished that deletion. An empty directory stands as well: no tombstone says that the end
     * is over.
     */
    private static boolean holdsAStore(Path directory) {
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try {
            return !ArchiveDeletion.holdsOnlyTombstone(directory);
        } catch (IOException _) {
            return true;
        }
    }
}
