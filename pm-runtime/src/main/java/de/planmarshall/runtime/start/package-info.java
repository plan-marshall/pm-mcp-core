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
 * The start sequence of the runtime up to the socket bind: the singleton lock
 * ({@link de.planmarshall.runtime.start.RuntimeLock}), the removal of a stale socket and runtime record under
 * it, the verification of the base directory and its permissions
 * ({@link de.planmarshall.runtime.start.BaseDirectoryCheck}), the bounded verification, and a fresh runtime token
 * ({@link de.planmarshall.runtime.start.RuntimeTokenFile}), in the order of
 * {@link de.planmarshall.runtime.start.StartupSequence}.
 * <p>
 * The bounded verification (step 4) does only work whose cost does not grow with the number of projects, plans or
 * jobs, and no store or unit work. It verifies the audit chain through the seam
 * {@link de.planmarshall.runtime.start.AuditChainVerification}, which the package
 * {@code de.planmarshall.runtime.audit} implements; while the assembly wires no implementation,
 * {@link de.planmarshall.runtime.start.AuditChainVerification#NONE} answers that no chain exists. A broken chain names
 * its reason ({@code link_broken}, {@code missing}, {@code reset}, {@code truncated} or {@code head_mismatch}) and, for
 * {@code link_broken}, the first broken line; it is logged with both and handed to the audit sink as an
 * {@code audit_chain_broken} record carrying {@code details.reason}, {@code details.first_broken_line} and
 * {@code details.os_principal}. It is never repaired and never stops the start, and the outcome of the verification
 * is carried in the ready outcome for the status to show.
 * <p>
 * The drain ({@link de.planmarshall.runtime.start.RuntimeDrain}) ends the runtime on {@code SIGTERM}/{@code SIGINT}
 * and on the stop endpoint: jobs, workers, the LSP pool and the web listener join it as
 * {@link de.planmarshall.runtime.start.DrainParticipant}s, which stop admitting, end what is idle, get quiet within
 * the drain timeout or have what still runs terminated, and close. The drain then removes the runtime record, the
 * token and the socket and releases the singleton lock. The drain timeout is {@code drain_timeout_seconds} of
 * {@code machine-config.json} ({@link de.planmarshall.runtime.start.DrainTimeout}), 600 seconds by default; an
 * invalid value falls back to the default. The job runner joins as
 * {@link de.planmarshall.runtime.start.JobDrainParticipant}: a job created during the drain is recorded
 * {@code queued} and never spawned, the running jobs are waited for up to the drain timeout, those still running after
 * it are terminated and recorded {@code killed}, and every job still queued is settled {@code killed} without a signal
 * when the drain closes the participant.
 * <p>
 * The drain carries the operator's ask ({@link de.planmarshall.runtime.start.RuntimeDrain.Ask}): {@code when}
 * ({@code drain} or {@code now}), {@code then} ({@code exit} or {@code restart}) and who asked it ({@code operator},
 * {@code signal} or {@code service_manager}). A stop with {@code now} cuts the wait to zero
 * ({@link de.planmarshall.runtime.start.RuntimeDrain#cutNow()}), and a drain the operator asked can be withdrawn while
 * its wait runs ({@link de.planmarshall.runtime.start.RuntimeDrain#withdraw()}): every participant readmits through
 * {@link de.planmarshall.runtime.start.DrainParticipant#readmit()}, the runtime returns to {@code running} and one
 * withdrawal is recorded; a failed readmit still returns to running, audits and announces the withdrawal with the
 * failed participant named, and a signal, service-manager or already-stopping drain refuses with
 * {@code not_withdrawable}.
 * The drain maps its phase to {@link de.planmarshall.runtime.start.RuntimeLifecycle}, which also reads the installed
 * version from {@code state/runtime.json}. {@link de.planmarshall.runtime.start.RuntimeRestart} finishes a
 * {@code then: restart} drain: it starts the detached successor once through {@code OnDemandStart}, or under the
 * service manager returns the exit code 75 for the caller to exit with. {@link de.planmarshall.runtime.start.RuntimeControl} is the logic of the
 * operator's stop, withdraw and restart acts: it checks the operator-channel port, appends the operator audit record
 * with the channel and announces the matching event once.
 * <p>
 * {@link de.planmarshall.runtime.start.RuntimeResponsiveness} is the status report "not responding":
 * {@code statusOf(RuntimeSelfWatch)} carries the late heartbeat with its age or {@code running} with fresh
 * heartbeats, and the pure classifier yields not running, not responding with the recorded pid, not responding with
 * the heartbeat's age, or running from the values the client read.
 * <p>
 * The per-project recovery ({@link de.planmarshall.runtime.start.ProjectRecovery}) runs after the bind, never
 * before: lazily on the first call addressing a project, which waits at most the project recovery wait of 10 seconds
 * and is then answered {@code runtime_recovering}, and for every enrolled project
 * ({@link de.planmarshall.runtime.start.EnrolledProjects}, filled by the enrolment store through
 * {@code EnrolledProjects.of}) in a background pass, which then submits its background task once, the hand-over of
 * the owed audit records of projects no longer enrolled. Each project is recovered once per runtime instance, by
 * whichever trigger comes first. Its eleven steps ({@link de.planmarshall.runtime.start.RecoveryStep}) run in the
 * order of the specification, from the enrolment integrity and the owed enrolment audit records to the baseline
 * worktree sweep; a failed step stops the recovery of its project only. A step whose store or component does not
 * exist yet is a named seam that reports that it is not implemented in this runtime.
 * {@link de.planmarshall.runtime.start.ProjectRecovery#withEnrolment} builds the two enrolment steps from the
 * enrolment store; a constructor given a step list without them uses a seam for each. Its overload that takes a
 * {@link de.planmarshall.runtime.start.JobRecoveryStep} places it as step 3.
 * {@link de.planmarshall.runtime.start.ProjectRecovery#withOnboardingEntries} builds the recovery of the onboarding
 * entries listed by {@link de.planmarshall.runtime.start.OnboardingEntries}, over the entry job stores and journals.
 * <p>
 * Six steps are implemented:
 * <ul>
 * <li>{@link de.planmarshall.runtime.start.EnrolmentIntegrityStep}, step 1, settles a stopped write of the enrolment
 * pair and runs the enrolment check under the project's enrolment lock; a refusal fails the step and blocks only its
 * project.</li>
 * <li>{@link de.planmarshall.runtime.start.OwedEnrolmentAuditStep}, step 2, hands over the audit records the
 * project's enrolment writes still owe under the project's lock; a record the sink refuses again stays owed and is no
 * failure. Its {@code unenrolledPass} is the background task for the projects no longer enrolled.</li>
 * <li>{@link de.planmarshall.runtime.start.JobRecoveryStep}, the jobs part of step 3, settles every job the previous
 * runtime left {@code queued} or {@code running} as {@code killed}, never adopting or executing one again: a queued
 * job, an in-process operation and a job spawned before the system boot are not signalled, a job without a recorded
 * PID is not signalled and gets the audit note {@code orphan unidentifiable}, and a live process group of any other
 * job, found by {@code kill(-pgid, 0)}, is terminated. The ended job's job-private directory is removed; the
 * worker part that fences and leases workers is a seam.</li>
 * <li>{@link de.planmarshall.runtime.start.LeaseRecoveryStep} releases the slot of a job whose record already carries
 * an end fate, at the next start and with the audit record {@code slot_released}: the model slots of the machine in one
 * store transaction of {@link de.planmarshall.runtime.launch.ModelSlotScheduler}, and the build slots through the sweep
 * of the lease stores it is given, whose key is the id of the job that holds the lease. The evidence is the job record,
 * read by {@link de.planmarshall.runtime.start.EndFateEvidence}; only a settled record releases a slot, and only for a
 * holder that is not alive. Every other lease of the project whose holder is dead is marked orphaned and kept.</li>
 * <li>{@link de.planmarshall.runtime.start.JournalRollForwardStep}, over a seam, rolls forward the interrupted journal of every
 * scope of the project ({@link de.planmarshall.runtime.start.JournalRollForwardStep.ProjectScopes}) under the key of
 * the scope; an invariant violation or a refused store is a failure of its scope and modifies nothing.</li>
 * <li>{@link de.planmarshall.runtime.start.CrossScopeReconciliationStep}, over a seam, runs, after the roll-forward, the cross-scope
 * reconcilers registered for the project
 * ({@link de.planmarshall.runtime.start.CrossScopeReconciliationStep.ProjectReconcilers}).</li>
 * </ul>
 * <p>
 * The resume of the move between the credential stores
 * ({@link de.planmarshall.runtime.start.CredentialStoreMoveResume}) is machine-wide and no recovery step: the
 * assembly runs it once after the bind. From the record {@code state/credential-store-move.json} it starts a move cut
 * before the switch again from the first entry, finishes the deletion from the old store of a move cut after the
 * switch, and does nothing when no move is open.
 * <p>
 * The periodic sweep ({@link de.planmarshall.runtime.start.PeriodicSweep}) ticks at half the heartbeat threshold and
 * runs its steps over the enrolled projects whose recovery has finished once the period has passed since the last run
 * ({@link de.planmarshall.runtime.start.RuntimeSelfWatch#SWEEP_PERIOD}, the heartbeat threshold times the sweep
 * multiple of the module's {@code self-watch.properties}); a project still recovering is taken up by the next run. Its
 * steps ({@link de.planmarshall.runtime.start.SweepStep}) remove the technical residue; today that is
 * {@link de.planmarshall.runtime.start.PendingEntryRecordsSweep}, which removes the directory of a pending entry whose
 * removal a stop cut off, by the evidence of its four stores absent from the sidecar and the filesystem and never by its
 * age (an open entry never expires), in one transaction of the workspace scope with one owed
 * {@code pending_entry_removed} audit record per directory, each
 * under a {@code transaction_id} of its own; the directories are deleted after the commit. The assembly registers the
 * steps. The period is derived from the heartbeat threshold and is not a constant of its own. A failing step is logged
 * and does not stop the run; the drain stops the schedule and unregisters the sweep's heartbeat.
 * <p>
 * The self-watch ({@link de.planmarshall.runtime.start.RuntimeSelfWatch}) keeps the two heartbeats — the drive loop's,
 * stamped by the assembly on every pass through {@link de.planmarshall.runtime.start.Heartbeat#stamp()}, and the
 * periodic sweep's, stamped at every tick — and a watchdog thread of its own writes one thread dump per late episode of
 * a heartbeat ({@link de.planmarshall.runtime.log.RuntimeLogMessages.WARN#SELF_WATCH_HEARTBEAT_LATE}). The age is awake
 * time, so a sleep of the machine writes no dump, and nothing is stopped or restarted.
 * {@link de.planmarshall.runtime.start.RuntimeSelfWatch#late()} is the read of the late heartbeats that the status
 * report consumes.
 * <p>
 * The stalled-scope detection ({@link de.planmarshall.runtime.start.StalledScopeDetector}) decides on read whether a
 * plan or an epic is held {@code stalled}: it awaits no event and has made no transition and no task progress for at
 * least the stalled threshold, read from {@code pm.runtime.stalled-threshold-seconds} in the module's
 * {@code stalled-scope.properties}, while it is neither paused, nor in an operator wait, nor under a hold of
 * another kind. The idle span counts awake time only: {@link de.planmarshall.runtime.start.SleepSpanObserver} keeps the
 * sleep spans over which the two monotonic clocks — the awake {@link de.cuioss.tools.concurrent.Ticker} and the
 * sleep-counting {@link de.planmarshall.runtime.start.BootTimeTicker} — diverge by more than the clock gap threshold of
 * {@code clock-gap.properties}, and the detector excludes them, so a sleep opens no hold and a hold already open stays
 * open. The idle span is the awake time since the progress stamp
 * {@link de.planmarshall.runtime.start.ProgressAwakeStamps} carries, which the workflow engine writes; without a stamp
 * it falls back to the wall-clock idle at the first sighting. {@link de.planmarshall.core.store.PauseSlices} attributes
 * a kept {@link de.planmarshall.core.store.SleepSpan} as a {@code paused} slice of a wait interval. The hold carries the
 * scope's position — the call path of the scope's call stack from the root frame
 * outward and the plan instance version in force — and declares the shared shapes {@link
 * de.planmarshall.runtime.start.Awaited} and {@link de.planmarshall.runtime.start.CorrelationIds} that the hold
 * {@code overdue} fills; a stalled scope awaits nothing and its status names none of the objects the shapes identify,
 * so its hold populates neither. The hold is never stored; its
 * first detection in an episode hands one {@code plan_stalled} audit record over, which carries the position and the
 * correlation ids its status names, and announces the hold, a detection that finds the scope moved on announces the
 * report {@code plan.hold_released}, and the hold's count is what a {@code needs_operator} summary counts on read.
 * Its acts are {@code plan-and-epic-control}'s.
 * <p>
 * The overdue-wait detection ({@link de.planmarshall.runtime.start.OverdueWaitDetector}) decides on read whether a
 * plan or an epic resting in a stall-watched wait is held {@code overdue} (Runtime Lifecycle Specification, Overdue
 * Waits): with cause {@code no_change} after no observed change for the overdue factor (3) times the expected
 * duration recorded with the wait, or with cause {@code long_running} after the wait lasted the long-wait factor (10)
 * times it, whatever changed. Time a provider deferred counts toward both spans; a paused or pausing plan, a scope in
 * an operator wait and a scope under an integrity hold are never overdue. The detector keeps its episodes in memory;
 * the first detection of an episode hands one {@code plan_overdue} transition record with outcome {@code warning} to
 * the audit sink and announces the hold, a change of cause continues the same episode and appends no second record,
 * and a release announces {@code plan.hold_released}. The hold carries its {@code awaited} wait, its cause facts and
 * the scope's position and is never stored. {@link de.planmarshall.runtime.start.OverdueNeedsOperator} implements
 * {@code NeedsOperatorSource} for the kind {@code overdue} over the current holds. The acts {@code observe_now} and
 * {@code cancel_run} are built over the ports {@link de.planmarshall.runtime.start.WaitObservation} and
 * {@link de.planmarshall.runtime.start.RunCancelPort} by {@link de.planmarshall.runtime.start.OverdueActs}; the
 * provider adapters and the endpoints are owed to the assembly.
 * <p>
 * The version-mismatch detection ({@link de.planmarshall.runtime.start.RelayVersionCheck}) compares the
 * {@code PM-MCP-Relay-Version} header of every relayed request with the version of the runtime; a request without
 * the header is ignored. A relay of another version forwards normally. The mismatch is operator-only
 * ({@code PM-DIST-4}): once per distinct relay version per runtime instance it is handed to the audit sink as a
 * {@code relay_version_mismatch} record with both versions and logged, and the latest mismatch is kept, with the
 * recommended {@code pm-operator drain}, for {@code pm-operator status}. No representation carries it, and the
 * detection state is not persisted.
 * <p>
 * Besides the on-demand start, the runtime can register itself as a per-user service that starts it at login and
 * restarts it on failure (the service-managed start mode): {@link de.planmarshall.runtime.start.ServiceUnitFile}
 * renders, writes and removes the {@code launchd} LaunchAgent or the {@code systemd --user} unit,
 * {@link de.planmarshall.runtime.start.ServiceManager} loads and unloads it through {@code launchctl} or
 * {@code systemctl}, and {@link de.planmarshall.runtime.start.ServiceUnitInstaller} combines both into install,
 * uninstall and the restore of a failed load: the unit in force is kept beside the unit before the new one is
 * written, written back and loaded again when the load of the new unit fails, or, when no unit was installed, the new
 * file is removed and nothing is unloaded. A caller that ends between the unload and the load of a reinstall (on
 * macOS) leaves the kept unit behind, and {@link de.planmarshall.runtime.start.ServiceUnitInstaller#restore()}, the
 * restore step a start runs first, writes it back and loads it; the assembly does not wire that step yet.
 */
@NullMarked
package de.planmarshall.runtime.start;

import org.jspecify.annotations.NullMarked;
