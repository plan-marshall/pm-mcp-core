/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
/**
 * The JSON and JSONL state stores (PM-IMPL-2, PM-IMPL-7): how a store is read, written, recovered and verified, the
 * store layout of workspace, project and machine, and the global lock order.
 * <ul>
 * <li><em>Format versions and refusals</em>: every document and record carries a {@code format_version}, and a reader
 * accepts exactly the current one. What it refuses is a {@link de.planmarshall.core.store.StoreRefusal} naming the
 * file and both versions, and it is never rewritten; the codecs read through the one strict reading of
 * {@code StrictJson}.</li>
 * <li><em>Writes and lock-free reads</em>: a store is replaced by atomic rename
 * ({@link de.planmarshall.core.store.AtomicStoreFile}) and read without a lock
 * ({@link de.planmarshall.core.store.StoreSnapshot}); a JSONL store grows only by appends under its lock, and a torn
 * last line is repaired at the tail with an audit record ({@link de.planmarshall.core.store.JsonlStoreFile}).</li>
 * <li><em>The transaction journal</em>: the stores of a scope ({@link de.planmarshall.core.store.JournalScope}) are
 * written by a {@link de.planmarshall.core.store.ScopeTransaction} that stages every target, writes its
 * {@link de.planmarshall.core.store.TransactionJournal}, applies the targets, records their digests and closes the
 * journal; {@link de.planmarshall.core.store.JournalRecovery} rolls a stopped transaction forward. A target replaces,
 * appends to or deletes a store.</li>
 * <li><em>Digests</em>: the {@link de.planmarshall.core.store.DigestSidecar} of a scope records the size and SHA-256
 * of its stores, only through the journal. {@link de.planmarshall.core.store.ScopeIntegrity} decides an edit outside
 * a transaction only under the lock of the scope, reports it as unverified without the lock, and re-records a digest
 * when an edit is accepted.</li>
 * <li><em>Writes across scopes</em>: an {@link de.planmarshall.core.store.OrderedWrite} writes the authoritative store
 * first and every derived store after it, one lock at a time, and a
 * {@link de.planmarshall.core.store.CrossScopeReconciler} completes the derived writes a crash left undone.</li>
 * <li><em>Plan overrides</em>: a plan's own values ({@link de.planmarshall.core.store.PlanOverrides}), kept in
 * {@code plans/<plan_id>/overrides.json} and written through the plan's transaction under the revision rule by
 * {@link de.planmarshall.core.store.PlanOverridesStore}.</li>
 * <li><em>The project's kit</em> (PM-SKILL-6): {@link de.planmarshall.core.store.ProjectKitStore} reads and writes the
 * member {@code kit} of {@code local-config.json} and keeps every other byte of the operator's file.</li>
 * <li><em>Locks and leases</em>: the key of every lock in the total lock order
 * ({@link de.planmarshall.core.store.LockKey}) and the lease stores of the machine.</li>
 * <li><em>Project enrolments</em> (PM-EXEC-2, PM-MIG-1): the typed, closed enrolment of a project
 * ({@link de.planmarshall.core.store.ProjectEnrolment}, read and written by
 * {@link de.planmarshall.core.store.EnrolmentCodec}), its integrity sidecar record
 * ({@link de.planmarshall.core.store.EnrolmentSidecar}), the store of one file per project under its own lock
 * ({@link de.planmarshall.core.store.EnrolmentStore}), which stages the file and its sidecar completely before it
 * renames them into place and settles a stopped write of the pair
 * ({@link de.planmarshall.core.store.PairRecovery}), and the lifecycle gate compiled into the release
 * ({@link de.planmarshall.core.store.LifecycleGate}). The key and the HMAC belong to the runtime, not to this
 * package.</li>
 * <li><em>The workflow state store</em> (PM-ARCH-6, PM-WF-16): the status document {@code mcp/status.json} of a
 * plan, epic or workspace scope ({@link de.planmarshall.core.store.WorkflowStatus}), read and written by
 * {@link de.planmarshall.core.store.WorkflowStatusCodec}: the members the engine owns are typed (position, call
 * stack, loop-back accounting, bindings, condition overlay, the two caps of the commit sub-process), every other
 * member of the closed schema is kept as raw JSON and written back unchanged. The retry counts of the server-rule
 * retries are typed as {@link de.planmarshall.core.store.RetryCounters} and never reset by a restart (PM-WF-7). The
 * two caps of {@code git.commit-fix} are typed as {@link de.planmarshall.core.store.CommitAttemptCaps} and counted by
 * {@link de.planmarshall.core.store.CommitAttemptCounter}. The waiver requests of a
 * plan are typed as its member {@code waiver_requests[]} ({@link de.planmarshall.core.store.WaiverRequest} with the
 * closed {@link de.planmarshall.core.store.WaiverRequestOutcome}), without a time limit (PM-SEC-3).
 * {@link de.planmarshall.core.store.WorkflowStatusStore} reads the store without a lock and writes it only as a
 * target of the caller's {@link de.planmarshall.core.store.ScopeTransaction}.</li>
 * <li><em>The pending entry</em> (PM-CLIENT-1): the directory {@code pending/<entry_id>/} of the workspace scope
 * ({@link de.planmarshall.core.store.PendingEntryStore}), the state store of the bootstrap of an entry a client opens
 * for a scope that does not exist yet, named by its {@link de.planmarshall.core.store.EntryId}: the record
 * {@code entry.json} ({@link de.planmarshall.core.store.PendingEntryRecord}, read and written by
 * {@link de.planmarshall.core.store.PendingEntryCodec}; the envelope and the members the engine owns are typed,
 * {@code facts}, the recipe's {@code params} and {@code options} kept as raw JSON), the source directory with its
 * manifest ({@link de.planmarshall.core.store.SourceManifest}, read and written by
 * {@link de.planmarshall.core.store.SourceManifestCodec}), the question and decision stores and the transcript.
 * {@link de.planmarshall.core.store.PendingEntryStore} allocates a fresh id and creates, replaces, verifies and removes
 * the entry's stores as targets of the caller's workspace {@link de.planmarshall.core.store.ScopeTransaction}, lists
 * only the directories whose name parses as an entry id, and {@link de.planmarshall.core.store.PendingEntryCreation}
 * moves the entry's stores into the scope it creates.</li>
 * <li><em>The cleanup journal</em> (PM-ARCH-10): {@code state/cleanup.jsonl} of the machine scope
 * ({@link de.planmarshall.core.store.CleanupEvent}, read and written by
 * {@link de.planmarshall.core.store.CleanupEventCodec}), its identity
 * ({@link de.planmarshall.core.store.CleanupJobId}), its fold and kept list
 * ({@link de.planmarshall.core.store.CleanupJournal}), the operator's decisions
 * ({@link de.planmarshall.core.store.CleanupDecisions}) and the recurring-waiver count over the audit log
 * ({@link de.planmarshall.core.store.RecurringWaivers}).</li>
 * <li><em>The job records</em> (PM-EXEC-4, PM-ARCH-7): {@code jobs/<job_id>.json} of a project, of the machine scope
 * and of an onboarding entry ({@link de.planmarshall.core.store.JobRecord}, read and written by
 * {@link de.planmarshall.core.store.JobRecordCodec}), the write-ahead journal of one job named by its
 * {@link de.planmarshall.core.store.JobId}, which owns the job kinds: every member this package writes is typed,
 * {@code worker} and {@code gate_facts} kept as raw JSON. {@link de.planmarshall.core.store.JobRecordStore} allocates a
 * fresh id and writes the record at its fixed points (queued, write-ahead, post-spawn, fate), each an atomic replace
 * under the lock of the scope that owns the job: the plan, epic or workspace lock, the project's queue lock for a
 * worker, the machine queue lock {@code machine/locks/queue.lock} for the machine scope and the entry lock
 * {@code onboardings/locks/<entry_id>.lock} for a probe of an onboarding entry. The raw log {@code <job_id>.log} lies
 * beside the record.</li>
 * <li><em>The audit log</em> (PM-SEC-6): {@code logs/audit.jsonl} as a hash chain
 * ({@link de.planmarshall.core.store.AuditLog}) of records ({@link de.planmarshall.core.store.AuditRecord}), each
 * naming the SHA-256 of the line before it, appended through the JSONL append path under the audit lock, the leaf of
 * the lock order. The formats of the head {@code logs/audit.head} ({@link de.planmarshall.core.store.AuditHeadRecord})
 * and of the audit index {@code logs/audit-index.jsonl} ({@link de.planmarshall.core.store.AuditIndexEntry}) are read
 * and written, with the records, by {@link de.planmarshall.core.store.AuditCodec}; the keyed head, the rotation and the
 * index are the runtime's, behind the seam {@link de.planmarshall.core.store.AuditAnchor} the log calls under the
 * audit lock. {@link de.planmarshall.core.store.AuditLogSink} is the production audit sink: every record a component
 * hands over becomes one record of the chain.</li>
 * <li><em>The operator's waivers</em> (PM-SEC-3): the append-only waiver log {@code waivers.jsonl} of a plan
 * ({@link de.planmarshall.core.store.WaiverLog} of {@link de.planmarshall.core.store.WaiverRecord}, read and written
 * by {@link de.planmarshall.core.store.WaiverRecordCodec}) and its consumption log {@code waiver-consumptions.jsonl}
 * ({@link de.planmarshall.core.store.WaiverConsumptionLog} of
 * {@link de.planmarshall.core.store.WaiverConsumptionRecord}, read and written by
 * {@link de.planmarshall.core.store.WaiverConsumptionCodec}), each appended only as a target of the plan's
 * {@link de.planmarshall.core.store.ScopeTransaction}; a revocation is a new line, and the last readable line of a
 * waiver is its current state.</li>
 * <li><em>The self-review rounds</em> (PM-WF-29): the append-only {@code self-review-rounds.jsonl} of a plan
 * ({@link de.planmarshall.core.store.SelfReviewRoundLog} of
 * {@link de.planmarshall.core.store.SelfReviewRoundRecord}, read and written by
 * {@link de.planmarshall.core.store.SelfReviewRoundCodec}), from which the next round and the landing fact
 * {@code self_review} are taken.</li>
 * <li><em>The question log</em> (PM-WF-12): the append-only {@code questions.jsonl} of a plan, an epic, the workspace
 * and a pending entry ({@link de.planmarshall.core.store.QuestionLog} of
 * {@link de.planmarshall.core.store.QuestionRecord}, read and written by
 * {@link de.planmarshall.core.store.QuestionRecordCodec}), which holds under the scope lock that a question is closed
 * by exactly one line and that an answer names the current revision, returning a broken invariant as a
 * {@link de.planmarshall.core.store.QuestionRefusal}; an entry's log moves into the scope the entry creates.</li>
 * <li><em>The plan's history</em> (PM-WF-16): the append-only {@code mcp/history.jsonl} of a plan
 * ({@link de.planmarshall.core.store.PlanHistory} of {@link de.planmarshall.core.store.PlanHistoryLine}, read and
 * written by {@link de.planmarshall.core.store.PlanHistoryCodec}), one line per state entered and left, per
 * sub-workflow called and returned and per instance version taking force, appended as a target of the plan's
 * {@link de.planmarshall.core.store.ScopeTransaction}; the runtime derives every node's state from it.</li>
 * <li><em>The per-project machine store</em> (PM-ARCH-1): {@code projects/<project_id>/} with its directories and its
 * identity record {@code store.json} ({@link de.planmarshall.core.store.ProjectStore},
 * {@link de.planmarshall.core.store.ProjectStoreIdentity}, read and written by
 * {@link de.planmarshall.core.store.ProjectStoreIdentityCodec}), created under the workspace lock and read as present,
 * absent or unreadable; nothing with state lies below the repository.</li>
 * <li><em>The operator's projects</em> (PM-EXT-8): {@code explorer.json} of the machine, the favourite project ids in the
 * operator's order and, per project, its last act and the acts per UTC day of the compiled window
 * ({@link de.planmarshall.core.store.ExplorerStore}, read and written by
 * {@link de.planmarshall.core.store.ExplorerCodec}); a write prunes the days outside the window and the entries of a
 * project no longer enrolled, and {@link de.planmarshall.core.store.ExplorerStore.Snapshot} answers the most used and the
 * most recent projects. The data is operator data only and never reaches a model.</li>
 * <li><em>The derived facts store</em> (PM-EXT-6, PM-IMPL-2): {@code derived-facts.json} of a project, the cache of the
 * values the server can observe ({@link de.planmarshall.core.store.DerivedFacts}, read and written by
 * {@link de.planmarshall.core.store.DerivedFactsCodec}): the entries by key, each carrying its kind, its value as a
 * {@link de.planmarshall.core.role.corpus.JsonValue} tree, its derivation, its input digest, its instant, its state
 * and its failure record; the closed {@link de.planmarshall.core.store.DerivedFactKind} enumeration and the
 * {@link de.planmarshall.core.store.DerivedFactKinds} registry through which a consumer binds a kind to its value
 * schema; and the store {@link de.planmarshall.core.store.DerivedFactStore} with the input-digest recompute rule, the
 * fixed network validity period, the {@code stale} and {@code failed} operations, the readings of
 * {@link de.planmarshall.core.store.DerivedFactReading} and the operator-only projection. No concrete kind is
 * registered here.</li>
 * <li><em>The lesson store</em> (PM-IMPL-2, PM-IMPL-7): {@code lessons/<lesson_id>.md} of a project, one Markdown file
 * per lesson with its structured front matter ({@link de.planmarshall.core.store.Lesson}, read and written by
 * {@link de.planmarshall.core.store.LessonCodec}) and named by its {@link de.planmarshall.core.store.LessonId}: the id of
 * the current UTC hour and a per-hour sequence, the one resolver
 * ({@link de.planmarshall.core.store.LessonResolution}) with its four states and the three integrity states of the
 * sidecar, the revision of a body, the retirement with its closed verdicts, and the claim of a lesson by a plan, its
 * release and its end; {@link de.planmarshall.core.store.LessonSubmission} is the creating transition
 * {@code submit:lesson}, {@link de.planmarshall.core.store.LessonAudiences} the audience classification,
 * {@link de.planmarshall.core.store.UpstreamRelease} the operator's upstream release and
 * {@link de.planmarshall.core.store.ArchConstraintRecurrence} the recurrence and quiet-window retirement of an
 * {@code arch-constraint} lesson. {@link de.planmarshall.core.store.LessonStore} reads without a lock for a listing and
 * under the lock of the lesson scope for every decision, and writes only as a target of the caller's
 * {@link de.planmarshall.core.store.ScopeTransaction}.</li>
 * <li><em>The epic ledger's header</em> (PM-WF-15): {@code epic.json} of the git-tracked directory
 * {@code .marshall/epics/<epic_id>/} of the shared epic worktree
 * ({@link de.planmarshall.core.store.EpicHeader}, read and written by
 * {@link de.planmarshall.core.store.EpicHeaderCodec}; the intent block by
 * {@link de.planmarshall.core.store.EpicIntentCodec}). {@link de.planmarshall.core.store.EpicHeaderStore} reads the
 * document without a lock and writes it under the epic lock, its {@code update} as the one read-modify-write a writer
 * of any group of members uses, with no journal, sidecar or git: the ledger's integrity is
 * its git history, and the directory is a parameter because the epic ledger resolution seam belongs to the epic
 * packages.</li>
 * <li><em>The epic ledger's queue row</em> (PM-WF-15): {@code queue/<plan_id>.json} of the same directory, the row
 * {@link de.planmarshall.core.store.EpicQueueRow} with its closed status vocabulary and its partition, read and written
 * by {@link de.planmarshall.core.store.EpicQueueRowCodec} and created and replaced by
 * {@link de.planmarshall.core.store.EpicQueueStore} under the epic lock, which also assigns the row's position.</li>
 * <li><em>The epic inbox and the plan mailbox</em> (PM-WF-15): the append-only logs
 * {@code inbox.jsonl} of the epic ledger and {@code mcp/mailbox.jsonl} of the plan's machine-store directory, one
 * {@link de.planmarshall.core.store.MessageEvent} per line, read and written by
 * {@link de.planmarshall.core.store.MessageEventCodec}. {@link de.planmarshall.core.store.MessageLog} is their one
 * append-and-fold type, {@link de.planmarshall.core.store.EpicLedgerIds} allocates the never-reused identity, and
 * {@link de.planmarshall.core.store.EpicInbox} and {@link de.planmarshall.core.store.PlanMailbox} append under the epic
 * lock and the mailbox leaf lock.</li>
 * <li><em>The epic ledger's registers</em> (PM-WF-15): {@code register.jsonl} of the same directory, the finding or
 * watch {@link de.planmarshall.core.store.EpicRegisterItem} read and written by
 * {@link de.planmarshall.core.store.EpicRegisterItemCodec}, and the store
 * {@link de.planmarshall.core.store.EpicRegisterStore} whose current record of an item is its last readable line and
 * which appends every change under the epic lock.</li>
 * <li><em>The landing record and its envelope</em> (PM-WF-15, PM-WF-30): {@code landings.jsonl} of the epic ledger, one
 * {@link de.planmarshall.core.store.LandingRecord} per plan, whose envelope
 * {@link de.planmarshall.core.store.LandingEnvelope} is read and written by
 * {@link de.planmarshall.core.store.LandingEnvelopeCodec} and whose record is read and written by
 * {@link de.planmarshall.core.store.LandingRecordCodec}. {@link de.planmarshall.core.store.LandingStore} appends one
 * record per {@code plan_id} under the epic lock; {@link de.planmarshall.core.store.KeptLandingEnvelope} keeps an
 * undelivered envelope in the plan directory and {@link de.planmarshall.core.store.LandingDelivery} holds the read-back,
 * keep-or-retry, linkage and reconciliation rules.</li>
 * <li><em>The epic linkage and the enumeration</em> (PM-WF-15): {@link de.planmarshall.core.store.EpicLinkage} derives
 * the four linkage states from {@code origin.epic_id} and the two roots, identifying an epic by the {@code epic_id} of
 * its header; {@link de.planmarshall.core.store.EpicEnumeration} lists both roots with their per-root report and the
 * sibling listing.</li>
 * <li><em>The plan-task record</em> (PM-WF-14, R14): {@link de.planmarshall.core.store.PlanTaskRecord}, beside
 * {@code task-record.schema.json}, is the plan task {@code tasks/TASK-NNN.json} (distinct from the queue record
 * {@link de.planmarshall.core.queue.QueueTaskRecord}), read and written strictly in schema order by
 * {@link de.planmarshall.core.store.PlanTaskCodec}, with the status transitions and the dependency-ordered runnable
 * selection.</li>
 * <li><em>The task-graph check and guarded writer</em> (PM-WF-10, R14):
 * {@link de.planmarshall.core.store.TaskGraphValidator} checks the complete plan-task graph and returns Kahn's order
 * or a refused value naming its tasks; {@link de.planmarshall.core.store.PlanTaskWriter} runs the check before
 * staging task files through the plan's transaction.</li>
 * <li><em>The references record</em> (PM-WF-11, PM-WF-13, R13, R14):
 * {@link de.planmarshall.core.store.ReferencesRecord} is the plan's {@code references.json} (declared, derived and
 * realized footprint, unplanned changes, realized state and captured changes), read and written strictly in schema
 * order by {@link de.planmarshall.core.store.ReferencesCodec} and written through the plan's transaction by
 * {@link de.planmarshall.core.store.ReferencesStore}, which refuses a declared-file change after the outline gate,
 * read from the plan's status and never taken from the caller, except through its one re-derive entry, which changes
 * the declared and the derived files only.</li>
 * <li><em>The cross-plan merge mutex</em> (PM-WF-15): {@link de.planmarshall.core.store.MergeMutex} owns the machine
 * store {@code state/merge-queue.json} under {@code locks/merge.lock} with its FIFO admission queue, its holder lease
 * and its wait slice of reason {@code merge_mutex}, read and written strictly by
 * {@link de.planmarshall.core.store.MergeQueueCodec}; {@link de.planmarshall.core.store.CommitIdFormat} is the one
 * full commit-id pattern of the status schema.</li>
 * <li><em>The mailbox's delivery</em> (PM-WF-15): {@link de.planmarshall.core.store.MailboxDelivery} writes only into an
 * existing queue row's child plan of the named epic, reads the plan's own mailbox fail-open and acknowledges a message
 * under the leaf lock; and {@link de.planmarshall.core.store.ResumeAnchor} renders {@code resume_anchor.md} from the
 * rows and the header and writes it under the epic lock.</li>
 * </ul>
 * <p>
 * The package also holds the path confinement to the workspace root and its worktrees (PM-SEC-2): a project path is
 * accepted only when its canonical form lies inside the enrolled repository root or inside a live linked git worktree
 * of it ({@link de.planmarshall.core.store.PathConfinement}). The machine files below the instance directory are
 * outside this rule and have their own. The Project Resolution Rule maps a checkout path to its enrolled project and
 * to the main checkout or the worktree it lies in ({@link de.planmarshall.core.store.ProjectResolver},
 * {@link de.planmarshall.core.store.ProjectResolution}), reading the pointer files git writes with the recognition of a
 * linked worktree the confinement uses, and running no git process.
 * <p>
 * Specification:
 * <ul>
 * <li>{@code doc/specification/store-schemas/01-format-and-session-log.adoc}</li>
 * <li>{@code doc/specification/store-schemas/02-workflow-state-store.adoc}</li>
 * <li>{@code doc/specification/store-schemas/03-findings-and-review-records.adoc}</li>
 * <li>{@code doc/specification/store-schemas/09-derived-facts-and-build-timings.adoc}</li>
 * <li>{@code doc/specification/store-schemas/10-job-and-lesson-records.adoc}</li>
 * <li>{@code doc/specification/store-schemas/11-enrolment-store.adoc}</li>
 * <li>{@code doc/specification/store-schemas/12-machine-stores.adoc}</li>
 * <li>{@code doc/specification/store-schemas/13-leases-integrity-testing.adoc}</li>
 * <li>{@code doc/specification/store-schemas/14-plan-instance-waivers-questions.adoc}</li>
 * <li>{@code doc/specification/filesystem-layout.adoc}</li>
 * </ul>
 */
@NullMarked
package de.planmarshall.core.store;

import org.jspecify.annotations.NullMarked;
