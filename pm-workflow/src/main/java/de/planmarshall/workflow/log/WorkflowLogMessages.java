/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.log;

import lombok.experimental.UtilityClass;

import de.cuioss.tools.logging.LogRecord;
import de.cuioss.tools.logging.LogRecordModel;

/**
 * Log messages of the module {@code pm-workflow}.
 * <p>
 * Identifier ranges: INFO 001-099, WARN 100-199, ERROR 200-299. A new message takes the next free identifier of
 * its level.
 *
 * @since 0.1
 */
@UtilityClass
public final class WorkflowLogMessages {

    /** Prefix of all log messages of {@code pm-workflow}. */
    public static final String PREFIX = "PM_WORKFLOW";

    /** INFO level messages. */
    @UtilityClass
    public static final class INFO {

        /**
         * Logged when a load of a project's units from {@code .marshall/config/} found no finding ({@code PM-IMPL-5});
         * names the project id and the number of verified units, the plan unit and each phase sub-workflow counting as
         * one.
         * <p>
         * The component is {@code ProjectUnitLoader}.
         */
        public static final LogRecord PROJECT_UNITS_VERIFIED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(1)
                .template("Units of project '%s' verified: %s units")
                .build();

        /**
         * Logged when a load of the machine's units from {@code <PM_MCP_BASE>/workflows/} found no finding
         * ({@code PM-IMPL-5}); names the number of verified units.
         * <p>
         * The component is {@code MachineUnitLoader}.
         */
        public static final LogRecord MACHINE_UNITS_VERIFIED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(3)
                .template("Machine units verified: %s units")
                .build();

        /**
         * Logged when a composed version of a plan instance is staged in the caller's scope transaction
         * ({@code PM-IMPL-5}), together with its line of {@code instance/composition.jsonl} and the texts of the
         * sub-units it is the first version to name; names the version, the plan id and the composition event. The
         * files are written when the caller commits the transaction.
         * <p>
         * The component is {@code PlanInstanceStore}.
         */
        public static final LogRecord PLAN_INSTANCE_VERSION_RECORDED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(2)
                .template("Plan instance version %s of plan '%s' recorded for the event '%s'")
                .build();

        /**
         * Logged when {@code plan.allocate-remediation-tasks} staged the fix tasks of a remediation and their fresh
         * envelope in the caller's scope transaction ({@code PM-WF-7}); names the number of tasks, the envelope and
         * the plan. The files are written when the caller commits the transaction.
         * <p>
         * The component is {@code AllocateRemediation}.
         */
        public static final LogRecord REMEDIATION_ALLOCATED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(4)
                .template("%s remediation tasks in %s allocated for plan '%s'")
                .build();

        /**
         * Logged when the recovery withdraws a task that still waited for an answer, holding its envelope or
         * suspended, although a revision of its plan from a chat was applied: the plan's commit was made and the
         * withdrawal behind it stopped or failed (ADR {@code workflow-chat/005}); names the queue task, the plan and
         * the instant of the revision.
         * <p>
         * The component is {@code TaskProtocol}.
         */
        public static final LogRecord WAITING_TASK_WITHDRAWN_FOR_REVISION = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(5)
                .template("Waiting task '%s' of plan '%s' withdrawn for the revision recorded at %s")
                .build();
    }

    /** WARN level messages. */
    @UtilityClass
    public static final class WARN {

        /**
         * Logged once for every finding of a load of a project's units ({@code PM-IMPL-5}); names the file below the
         * project (for example {@code .marshall/config/finalize.pmwf}), the line ({@code 0} for a file that could not
         * be read) and the code of the finding (the parser refusal or verification rule, the wire id of an invariant
         * such as {@code INV-GEN-1}, {@code format_newer}, {@code declaration_invalid}, a pipeline rule,
         * {@code project_step_unbound}, {@code unit_missing} or {@code path_traversal_rejected}). The load returns no
         * unit; no default unit stands in for the refused one.
         * <p>
         * The component is {@code ProjectUnitLoader}.
         */
        public static final LogRecord PROJECT_UNIT_REFUSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(100)
                .template("Project unit '%s' refused at line %s by '%s', the plan lifecycle is refused with 'config_invalid'")
                .build();

        /**
         * Logged when a refused composition attempt is recorded in {@code instance/composition.jsonl}
         * ({@code PM-IMPL-5}); names the composition event, the plan id and the refusal
         * ({@code position_not_contained} or {@code invariant_failed}). No version file is written; the version in force
         * stays.
         * <p>
         * The component is {@code PlanInstanceStore}.
         */
        public static final LogRecord PLAN_INSTANCE_COMPOSITION_REFUSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(101)
                .template("Composition '%s' of plan '%s' refused with '%s', the version in force is kept")
                .build();

        /**
         * Logged when the grading harness could not be closed after the run's forms were graded or one of them was
         * refused ({@code PM-WORK-6}). The failure is the harness port implementation's; it is reported here and never
         * replaces the outcome the run is about to write. The component is {@code RoleGrader}.
         */
        public static final LogRecord GRADING_HARNESS_CLOSE_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(102)
                .template("The grading harness could not be closed, the run's outcome stands: %s")
                .build();

        /**
         * Logged once for every finding of a load of the machine's units ({@code PM-IMPL-5}); names the file below
         * {@code workflows/} (for example {@code workflows/finalize.pmwf}), the line ({@code 0} for a file that could
         * not be read) and the code of the finding (the parser refusal or verification rule, the wire id of an
         * invariant such as {@code INV-GEN-1}, {@code format_newer}, {@code declaration_invalid}, a pipeline rule,
         * {@code unit_unreadable}, {@code unit_too_large} or {@code path_traversal_rejected}). The load returns no
         * unit; no compiled default stands in for the refused one.
         * <p>
         * The component is {@code MachineUnitLoader}.
         */
        public static final LogRecord MACHINE_UNIT_REFUSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(103)
                .template("Machine unit '%s' refused at line %s by '%s', the plan lifecycle is refused with 'config_invalid'")
                .build();

        /**
         * Logged when the lesson claim of {@code start.create-scope} is refused by the lesson store; names the plan,
         * the lesson and the store's refusal. The refusal is recorded and never overridden: the plan is created
         * without the claim. The component is {@code CreateScopeSequence}.
         */
        public static final LogRecord LESSON_CLAIM_REFUSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(104)
                .template("The plan '%s' is created without its claim of the lesson '%s': %s")
                .build();

        /**
         * Logged by the startup reconciliation when the lesson a plan was created from cannot be claimed for it,
         * because another plan holds the claim or the store refuses it; names the plan, the lesson and the refusal.
         * The lesson is left as it is and never taken. The component is {@code LessonClaimReconciler}.
         */
        public static final LogRecord LESSON_CLAIM_LEFT = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(105)
                .template("The lesson claim of plan '%s' on lesson '%s' is not reconciled: %s")
                .build();

        /**
         * Logged by the creation of a plan when the pending entry it was created from was written again between the
         * move of its stores into the plan and its deletion; names the entry and the plan. The entry is kept whole,
         * so what was written there is not lost; the plan holds the entry as it was moved. The component is
         * {@code CreateScopeSequence}.
         */
        public static final LogRecord ENTRY_CHANGED_KEPT = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(106)
                .template("The pending entry %s changed after plan '%s' took it and is kept, not deleted")
                .build();

        /**
         * Logged when the delivered-answer record of a queue task is refused by the store as unreadable while a close
         * of the task would hand its answer on (a fallback, a resume check, the restart sweep, an acknowledgement);
         * names the task. The close is refused before the queue is written, the record is kept as evidence, and the
         * task stays as it is until the record is repaired or its scope ends. The refusal travels as the exception
         * of the record. The component is {@code TaskProtocol}.
         */
        public static final LogRecord ANSWER_RECORD_UNREADABLE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(107)
                .template("The delivered answer of task %s is unreadable; the task is kept and its close refused")
                .build();

        /**
         * Logged by the worktree initialisation of the execute phase when the worktree the status records is gone
         * while the plan's branch exists; names the plan, the recorded path and the branch. The worktree is created
         * again on that branch and recorded; no second branch is created. The component is {@code WorktreeInit}.
         */
        public static final LogRecord WORKTREE_RECREATED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(108)
                .template("The worktree of plan '%s' recorded at %s is gone and is recreated from its branch '%s'")
                .build();

        /**
         * Logged by a router of the execute phase when the status names no {@code remediation_cause} or one its row
         * does not route; names the router state, the plan and the cause. No route is assumed and the status is left
         * as it is; the state raises {@code guard_indeterminate}. The component is {@code CauseRouter}.
         */
        public static final LogRecord REMEDIATION_CAUSE_UNROUTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(109)
                .template("The router %s of plan '%s' has no route for the remediation cause '%s'")
                .build();

        /**
         * Logged when the call of {@code git.commit_and_push} found nothing to commit because the commit of the state
         * was made by an attempt that stopped before its transition was recorded; names the commit. Its rows are
         * written now, once. The component is {@code ChainTailCommit}.
         */
        public static final LogRecord COMMIT_ROWS_RECOVERED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(110)
                .template("The change ledger lacked the rows of commit %s, which an earlier attempt made")
                .build();

        /**
         * Logged when a forge refuses the fetch of an issue or a pull request of a start for its rate limit; names the
         * URL and the reset instant the forge reported. The source fails and is not fetched again by itself. The
         * component is {@code StartSources}.
         */
        public static final LogRecord SOURCE_RATE_LIMITED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(111)
                .template("The forge refused to read %s for its rate limit, which resets at %s; it is not tried again")
                .build();

        /**
         * Logged when the diffs of the changed files that hold a foreign pull request cannot be read; names its URL and
         * the provider's cause. The files stay flagged without a diff, so an acceptance covers no later head of them.
         * The component is {@code StartSources}.
         */
        public static final LogRecord FLAGGED_DIFFS_UNREAD = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(112)
                .template("The diffs of the flagged files of %s could not be read (%s), they are shown without one")
                .build();

        /**
         * Logged with the refusal when the references record of a plan cannot be read while a transition records
         * unplanned changes; the refusal names the file. The transition goes on and the changes are not recorded, also
         * not later. The component is {@code UnplannedChanges}.
         */
        public static final LogRecord UNPLANNED_CHANGES_UNRECORDED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(113)
                .template("The unplanned changes are not recorded, the references record cannot be read: %s")
                .build();

        /**
         * Logged when the metrics of a plan cannot be read, or differ from their recorded digest, while its end
         * closes the rows of a pause, a hold or a stall; names the cause, with the refusal where there is one. The
         * plan ends all the same, the file stays as it is, and the time of these waits is not recorded. The component
         * is {@code PlanEndActs}.
         */
        public static final LogRecord END_WAITS_UNRECORDED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(114)
                .template("The waits the end of plan '%s' closes are not recorded, the metrics cannot take them: %s")
                .build();

        /**
         * Logged when the planning tree of a plan cannot be removed after the plan has its own worktree; names the
         * tree, the plan and the failure of the port. The plan goes on, and the periodic sweep removes the tree. The
         * component is {@code WorktreeInit}.
         */
        public static final LogRecord PLANNING_TREE_KEPT = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(115)
                .template("The planning tree %s of plan '%s' is left to the sweep, it cannot be removed: %s")
                .build();
    }

    /** ERROR level messages. */
    @UtilityClass
    public static final class ERROR {

        /**
         * Logged once for every finding of a load of the default units from the classpath ({@code PM-IMPL-5}); names
         * the resource (for example {@code workflows/init.pmwf}), the line ({@code 0} for a resource that is missing or
         * cannot be read) and the code of the finding ({@code unit_missing}, {@code unit_unreadable}, the parser
         * refusal or the verification rule). A default unit that does not verify is a defect of the build.
         * <p>
         * The component is {@code DefaultUnitLoader}.
         */
        public static final LogRecord DEFAULT_UNIT_REFUSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(200)
                .template("Default unit '%s' refused at line %s by '%s'")
                .build();
    }
}
