/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.Objects;

import de.planmarshall.core.domain.TechnologyEvidence;

/**
 * Where a label of a deliverable or a task comes from (PM-SKILL-6). The set is closed: a label is derived from the
 * module record or a changed file, follows from a technology, is the task's activity, or is one of the two kinds the
 * role {@code outline} may add.
 *
 * @since 0.1
 */
public sealed interface LabelSource {

    /**
     * The ecosystem of the deliverable's module, as the module record names it.
     *
     * @param moduleId the module of the record
     * @since 0.1
     */
    record ModuleRecord(String moduleId) implements LabelSource {

        /** @throws NullPointerException if the module id is {@code null} */
        public ModuleRecord {
            Objects.requireNonNull(moduleId, "moduleId");
        }
    }

    /**
     * A technology detected on the deliverable's module.
     *
     * @param moduleId the module of the record
     * @param evidence the predicate of the detection rule that held, and what it matched
     * @since 0.1
     */
    record Detected(String moduleId, TechnologyEvidence evidence) implements LabelSource {

        /** @throws NullPointerException if a component is {@code null} */
        public Detected {
            Objects.requireNonNull(moduleId, "moduleId");
            Objects.requireNonNull(evidence, "evidence");
        }
    }

    /**
     * A file the deliverable changes: the technology it is attributed to, or an ecosystem it brings.
     *
     * @param path the repository-relative path of the file
     * @since 0.1
     */
    record ChangedFile(String path) implements LabelSource {

        /** @throws NullPointerException if the path is {@code null} */
        public ChangedFile {
            Objects.requireNonNull(path, "path");
        }
    }

    /**
     * A concern a technology implies.
     *
     * @param technology the technology that implies it
     * @since 0.1
     */
    record ImpliedBy(String technology) implements LabelSource {

        /** @throws NullPointerException if the technology is {@code null} */
        public ImpliedBy {
            Objects.requireNonNull(technology, "technology");
        }
    }

    /**
     * A technology that is the parent of another one.
     *
     * @param technology the technology whose parent the label is
     * @since 0.1
     */
    record ParentOf(String technology) implements LabelSource {

        /** @throws NullPointerException if the technology is {@code null} */
        public ParentOf {
            Objects.requireNonNull(technology, "technology");
        }
    }

    /**
     * A concern or an introduced technology the role {@code outline} added.
     *
     * @param reason the reason the role gave
     * @since 0.1
     */
    record AddedByOutline(String reason) implements LabelSource {

        /** @throws NullPointerException if the reason is {@code null} */
        public AddedByOutline {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * The activity of the task.
     *
     * @param activity what the task does
     * @since 0.1
     */
    record TaskWork(TaskActivity activity) implements LabelSource {

        /** @throws NullPointerException if the activity is {@code null} */
        public TaskWork {
            Objects.requireNonNull(activity, "activity");
        }
    }

    /**
     * The ecosystem {@code general} of an item, which passes the ecosystem axis for every task.
     *
     * @since 0.1
     */
    record EveryTask() implements LabelSource {
    }
}
