/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.log;

import de.cuioss.tools.logging.LogRecord;
import de.cuioss.tools.logging.LogRecordModel;
import lombok.experimental.UtilityClass;

/**
 * Log messages of the module {@code pm-runtime}.
 * <p>
 * Identifier ranges: INFO 001-099, WARN 100-199, ERROR 200-299. A new message takes the next free identifier of
 * its level.
 * Identifiers WARN 126 and 127, whose records of the corpus fetch moved with the fetch to the repository
 * {@code pm-mcp-verification}, are not reused.
 *
 * @since 0.1
 */
@UtilityClass
public final class RuntimeLogMessages {

    /** Prefix of all log messages of {@code pm-runtime}. */
    public static final String PREFIX = "PM_RUNTIME";

    /** INFO level messages. */
    @UtilityClass
    public static final class INFO {

        /**
         * Logged when the {@code hello} MCP tool is called.
         * <p>
         * The component is {@code HelloTool} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord HELLO_TOOL_INVOKED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(1)
                .template("Hello tool invoked for '%s'")
                .build();

        /**
         * Logged when the Unix socket is bound, restricted to mode {@code 0600} and recorded in
         * {@code state/runtime.json} (startup step 7).
         * <p>
         * The component is {@code SocketBinding} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord RUNTIME_READY = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(2)
                .template("Runtime ready on socket '%s' (pid %s)")
                .build();

        /**
         * Logged when the web listener has opened on its address and port.
         * <p>
         * The component is {@code WebListener} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord WEB_LISTENER_OPENED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(3)
                .template("Web listener open on %s:%s (lan: %s)")
                .build();

        /**
         * Logged when the web listener has closed (web access disabled, or the runtime stops).
         * <p>
         * The component is {@code WebListener} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord WEB_LISTENER_CLOSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(4)
                .template("Web listener on port %s closed")
                .build();

        /**
         * Logged when {@code POST /api/v1/runtime/stop} is accepted; the runtime exits with code {@code 0} shortly
         * after.
         * <p>
         * The component is {@code RuntimeApiResource} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord RUNTIME_STOP_REQUESTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(5)
                .template("Runtime stop requested through the local API")
                .build();

        /**
         * Logged at start with the core tools registered with their flat input schemas.
         * <p>
         * The component is {@code CoreTools} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord CORE_TOOLS_REGISTERED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(6)
                .template("Core tools registered: %s")
                .build();

        /**
         * Logged for every request to open the web listener, also one that finds it open, with the address, the
         * requested port ({@code 0} for any free port), the exposure and what asked for it
         * ({@code PUT /api/v1/web}).
         * <p>
         * The component is {@code WebListener} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord WEB_LISTENER_OPEN_REQUESTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(7)
                .template("Web listener open requested on %s:%s (lan: %s), cause: %s")
                .build();

        /**
         * Logged before the web listener closes, with what caused the close ({@code PUT /api/v1/web} or
         * {@code runtime shutdown}).
         * <p>
         * The component is {@code WebListener} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord WEB_LISTENER_CLOSING = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(8)
                .template("Web listener on port %s closing, cause: %s")
                .build();

        /**
         * Logged at start with the credential store the operator recorded in {@code credentials.store} of
         * {@code machine-config.json} ({@code os}, {@code file}, or {@code none} before the choice) and the keyring
         * service name of the instance; the runtime chooses no store by itself.
         * <p>
         * The component is {@code SecretStoreProducer} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord CREDENTIAL_STORE_SELECTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(9)
                .template("Credential store '%s' recorded, service name '%s'")
                .build();

        /**
         * Logged when a language server of the LSP pool answered {@code initialize}; names the executable, its process
         * id and the negotiated position encoding.
         * <p>
         * The component is {@code LspClient}.
         */
        public static final LogRecord LSP_STARTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(10)
                .template("Language server '%s' started (pid %s, position encoding %s)")
                .build();

        /**
         * Logged when the stale lease sweep of a lease store has finished, with the store and how many leases it kept,
         * marked orphaned and removed.
         * <p>
         * The component is {@code StaleLeaseSweep}.
         */
        public static final LogRecord STALE_LEASE_SWEEP_FINISHED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(11)
                .template("Stale lease sweep of '%s' finished: %s kept, %s orphaned, %s removed")
                .build();

        /**
         * Logged when {@code pm-operator runtime install} has written the per-user service unit and the service
         * manager has loaded it; names the unit file and the daemon it starts.
         * <p>
         * The component is {@code ServiceUnitInstaller}.
         */
        public static final LogRecord SERVICE_UNIT_INSTALLED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(12)
                .template("Service unit '%s' installed for daemon '%s'")
                .build();

        /**
         * Logged when {@code pm-operator runtime uninstall} has removed the per-user service unit and the service
         * manager has unloaded it, also when no unit was present; names the unit file. Not logged when the unload
         * ended the runtime that the service had started.
         * <p>
         * The component is {@code ServiceUnitInstaller}.
         */
        public static final LogRecord SERVICE_UNIT_UNINSTALLED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(13)
                .template("Service unit '%s' uninstalled")
                .build();

        /**
         * Logged when the bounded verification (startup step 4) has finished; names the outcome of the audit chain
         * verification ({@code intact}, {@code broken (reason '<reason>', first broken line <line>): <diagnostic>} or
         * {@code not verified (<reason>)}); the diagnostic names the file the line is counted in.
         * <p>
         * The component is {@code StartupSequence}.
         */
        public static final LogRecord BOUNDED_VERIFICATION_FINISHED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(14)
                .template("Bounded verification finished: audit chain %s")
                .build();

        /**
         * Logged when the drain of the runtime starts, before any drain participant is called; names the drain timeout
         * in seconds.
         * <p>
         * The component is {@code RuntimeDrain}.
         */
        public static final LogRecord RUNTIME_DRAIN_STARTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(15)
                .template("Runtime drain started, drain timeout %s seconds")
                .build();

        /**
         * Logged when the drain has removed the runtime record, the token and the socket and released the singleton
         * lock; names the participants that got quiet within the drain timeout, what was terminated after it, and the
         * exit code {@code 0}.
         * <p>
         * The component is {@code RuntimeDrain}.
         */
        public static final LogRecord RUNTIME_DRAINED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(16)
                .template("Runtime drained: %s ended, %s terminated, exit code %s")
                .build();

        /**
         * Logged when the per-project recovery of a project has finished, also a failed one; names the project id and
         * either the number of steps done or the step it failed in.
         * <p>
         * The component is {@code ProjectRecovery}.
         */
        public static final LogRecord PROJECT_RECOVERY_FINISHED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(17)
                .template("Recovery of project '%s' finished: %s")
                .build();

        /**
         * Logged after each run of the periodic sweep; names how many enrolled projects every step ran for without a
         * failure, how many were skipped because their recovery has not finished or failed, and how many had a failing
         * step.
         * <p>
         * The component is {@code PeriodicSweep}.
         */
        public static final LogRecord PERIODIC_SWEEP_FINISHED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(18)
                .template("Periodic sweep finished: %s projects swept, %s skipped, %s failed")
                .build();

        /**
         * Logged when {@code enrol} has written a project's enrolment file and its sidecar record under the project's
         * enrolment lock; names the project and whether it was enrolled as a pilot of the lifecycle gate. Its
         * {@code enrolment_written} audit record was owed in {@code enrolments/<project_id>.json.audit-intent} before
         * the write as an unconfirmed record, confirmed after the write and handed over, or stays owed there
         * ({@code PM_CORE-100}, {@code PM_RUNTIME-119}).
         * <p>
         * The component is {@code Enrolments}.
         */
        public static final LogRecord ENROLMENT_WRITTEN = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(19)
                .template("Enrolment of project '%s' written (pilot: %s)")
                .build();

        /**
         * Logged when {@code unenrol} has removed a project's enrolment file and its sidecar; the project's machine
         * store below {@code projects/<project_id>/} is untouched. Not logged when the project had no enrolment. Its
         * {@code enrolment_removed} audit record was owed in {@code enrolments/<project_id>.json.audit-intent} before
         * the removal as an unconfirmed record, confirmed after the removal and handed over, or stays owed there
         * ({@code PM_CORE-100}, {@code PM_RUNTIME-119}).
         * <p>
         * The component is {@code Enrolments}.
         */
        public static final LogRecord ENROLMENT_REMOVED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(20)
                .template("Enrolment of project '%s' removed, its project store kept")
                .build();

        /**
         * Logged when the re-baseline of {@code accept-edit enrolment} has rewritten the sidecar record of a project's
         * enrolment file over its current bytes. Its {@code enrolment_rebaselined} audit record was owed in
         * {@code enrolments/<project_id>.json.audit-intent} before the write as an unconfirmed record, confirmed after
         * the write and handed over, or stays owed there ({@code PM_CORE-100}, {@code PM_RUNTIME-119}).
         * <p>
         * The component is {@code Enrolments}.
         */
        public static final LogRecord ENROLMENT_REBASELINED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(21)
                .template("Enrolment of project '%s' re-baselined")
                .build();

        /**
         * Logged when a record that an earlier enrolment write owed (its hand-over was refused or stopped) is handed
         * over by a later enrolment operation or by the recovery sweep ({@code Enrolments.replayOwedAudit()}); names
         * the event, its transaction id and the project. A record handed over again after a stop carries the same
         * transaction id, by which the audit store drops the duplicate. An unconfirmed record (outcome
         * {@code failed}) handed over this way is logged {@code PM_RUNTIME-119} as well. Also logged for the records a
         * recovery sweep hands over before it throws for a project whose intent file was refused or failed on I/O: the
         * sweep continues past that project, so the records of the others are handed over and logged.
         * <p>
         * The component is {@code Enrolments}.
         */
        public static final LogRecord ENROLMENT_AUDIT_REPLAYED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(22)
                .template("Owed audit record '%s' of transaction '%s' for project '%s' handed over after an earlier refusal or stop")
                .build();

        /**
         * Logged when the audit log was rotated under the audit lock: closed by its {@code checkpoint} record, named
         * by an entry of the audit index {@code logs/audit-index.jsonl} and renamed; names the rotated file
         * {@code audit-<first_event_id>.jsonl} and its number of records, the checkpoint included. Also logged when
         * the next append completes a rotation a stop interrupted after its checkpoint.
         * <p>
         * The component is {@code AuditRotation}.
         */
        public static final LogRecord AUDIT_LOG_ROTATED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(25)
                .template("Audit log rotated to '%s' with %s records")
                .build();

        /**
         * Logged when {@code credentials.store} of {@code machine-config.json} is written under
         * {@code locks/machine-config.lock}; names the store ({@code os} or {@code file}), the writer
         * ({@code CREDENTIAL_STORE_ASPECT} or {@code STORE_MOVE}) and the new {@code revision}. A writer that does not
         * own the key is refused with {@code aspect_owned} and nothing is logged.
         * <p>
         * The component is {@code CredentialStoreChoice}.
         */
        public static final LogRecord CREDENTIAL_STORE_RECORDED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(26)
                .template("Credential store '%s' recorded by %s, machine configuration revision %s")
                .build();

        /**
         * Logged when a move between the credential stores starts, after its record
         * {@code state/credential-store-move.json} was written in phase {@code copying}; names the old and the new
         * store.
         * <p>
         * The component is {@code CredentialStoreMove}.
         */
        public static final LogRecord CREDENTIAL_STORE_MOVE_STARTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(27)
                .template("Credential store move from '%s' to '%s' started")
                .build();

        /**
         * Logged when a move between the credential stores has ended: the new store is recorded, every entry and the
         * integrity key are deleted from the old store, the {@code credential_store_moved} audit record is appended
         * and then the record is deleted; names both stores and the number of Token Lane entries in the new store, the
         * integrity key not counted, never a secret. Where the audit sink refuses the audit record the record of the
         * move is kept and nothing is logged, and the next start finishes the move again. Also logged when the start
         * completes a move a stop cut ({@code PM_RUNTIME-29}).
         * <p>
         * The component is {@code CredentialStoreMove}.
         */
        public static final LogRecord CREDENTIAL_STORE_MOVED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(28)
                .template("Credential store moved from '%s' to '%s', %s entries")
                .build();

        /**
         * Logged after the start completed a move between the credential stores that a stop cut; names both stores and
         * the phase of the record it was resumed from: {@code copying} (with the old store recorded, the copies were
         * deleted from the target and the move ran again from the first entry; with the target recorded, a stop
         * between the switch and the rewrite of the record, the deletion from the old store was finished) or
         * {@code switched} (the deletion from the old store was finished). Not logged when no move was open.
         * <p>
         * The component is {@code CredentialStoreMoveResume}.
         */
        public static final LogRecord CREDENTIAL_STORE_MOVE_RESUMED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(29)
                .template("Credential store move from '%s' to '%s' resumed from phase '%s' and completed")
                .build();

        /**
         * Logged when the post-spawn record of a process job is written with the PID and the process start of the
         * launch report; from this record on the job counts as running. Names the job id, its kind, its PID, which is
         * its process-group id, and its budget in seconds, which starts at the spawn. Not logged for a job whose
         * launcher wrote no launch report.
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord JOB_STARTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(30)
                .template("Job '%s' of kind '%s' started (pid %s, budget %s seconds)")
                .build();

        /**
         * Logged when the fate of a job is recorded: once in the one write of a job refused by its verification,
         * otherwise by the first step of its settlement; names the job id, the fate and the row of the outcome
         * derivation that decided it. Not logged when the fate step fails ({@code PM_RUNTIME-207}). Logged by the
         * runner only: a job the recovery of a project settles {@code killed} ({@code JobRecoveryStep}) is not logged
         * here.
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord JOB_SETTLED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(31)
                .template("Job '%s' settled with fate '%s' (outcome row %s)")
                .build();

        /**
         * Logged after the start completed the first recording of a credential store that a stop cut; names the store
         * recorded, the store the integrity key is deleted from and the phase of the record it was resumed from:
         * {@code copying} (the copy was removed from the store being recorded and the recording ran again, or, with
         * that store recorded already, the deletion of the key from the other store was finished) or
         * {@code switched} (the deletion of the key from the other store was finished). Not logged when no first
         * recording was open.
         * <p>
         * The component is {@code CredentialStoreMoveResume}.
         */
        public static final LogRecord CREDENTIAL_STORE_FIRST_RECORDING_RESUMED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(32)
                .template("First recording of credential store '%s' from '%s' resumed from phase '%s' and completed")
                .build();

        /**
         * Logged when a restore has written the bytes of the unit a reinstall kept back and loaded them: after a
         * failed load of the new unit, or at the restore step of a start after an interrupted reinstall. Names the
         * unit file. Logged after the kept pair was dropped and after the unit was loaded; not logged when the restore
         * or its load fails ({@code PM_RUNTIME-135}).
         * <p>
         * The component is {@code ServiceUnitInstaller}.
         */
        public static final LogRecord SERVICE_UNIT_RESTORED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(33)
                .template("Service unit '%s' restored and loaded from the copy a reinstall kept")
                .build();

        /**
         * Logged when a restore removes the new unit file because the reinstall kept no previous unit; nothing is
         * unloaded. Names the unit file. Logged after the kept pair was dropped; not logged when the drop fails
         * ({@code PM_RUNTIME-135}).
         * <p>
         * The component is {@code ServiceUnitInstaller}.
         */
        public static final LogRecord SERVICE_UNIT_RESTORE_WITHOUT_PREVIOUS = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(34)
                .template("Service unit '%s' removed, the reinstall kept no previous unit")
                .build();

        /**
         * Logged when the launch accepted a harness's self-update: the update evidence of its harness profile passed
         * and the version probe reported a version inside the profile's supported range. Names the harness id, the
         * recorded and the new version and the new digest; the store and its sidecar were rewritten in the same
         * transaction and the record {@code harness_updated} was audited. Never names a token or a credential.
         * <p>
         * The component is {@code HarnessVerifier}.
         */
        public static final LogRecord HARNESS_SELF_UPDATE_ACCEPTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(35)
                .template("Harness '%s' self-updated from version '%s' to '%s' (digest '%s')")
                .build();

        /**
         * Logged once the job runner reported the started job; names the worker generation, the role and the harness id
         * of the harness.
         * <p>
         * The component is {@code WorkerSupervisor}.
         */
        public static final LogRecord WORKER_GENERATION_STARTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(36)
                .template("Worker generation '%s' of role '%s' started on harness '%s'")
                .build();

        /**
         * Logged when a worker generation ended; names the generation, the role and the {@code EndCause} by its wire
         * name ({@code task_done}, {@code recycle}, {@code drain}, {@code pause_at_once}, {@code lost},
         * {@code off_track}, {@code start_failure} or {@code usage_limit}).
         * <p>
         * The component is {@code WorkerEnding}.
         */
        public static final LogRecord WORKER_GENERATION_ENDED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(37)
                .template("Worker generation '%s' of role '%s' ended with cause '%s'")
                .build();

        /**
         * Logged when a warm worker generation was recycled; names the generation, the role and what recycled it
         * ({@code idle}, {@code token_budget}, {@code tasks_per_generation}, {@code configuration_changed} or
         * {@code idle_yield}).
         * <p>
         * The component is {@code WorkerRecycling}.
         */
        public static final LogRecord WORKER_GENERATION_RECYCLED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(38)
                .template("Worker generation '%s' of role '%s' recycled for '%s'")
                .build();

        /**
         * Logged when {@code store.check} passed: one test entry of the chosen store was written, read back and
         * compared, and deleted. Names the store ({@code os} or {@code file}); never the test value.
         * <p>
         * The component is {@code CredentialStoreAspect}.
         */
        public static final LogRecord CREDENTIAL_STORE_CHECK_PASSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(40)
                .template("The credential store '%s' passed its check (write, read back, delete)")
                .build();

        /**
         * Logged when a provider passed every check of its kind ({@code providers.verify}): names the provider and the
         * number of check lines. Never the credential or the provider's answer.
         * <p>
         * The component is {@code ProviderVerification}.
         */
        public static final LogRecord PROVIDER_VERIFIED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(41)
                .template("Provider '%s' verified (%s check lines)")
                .build();

        /**
         * Logged when the launcher started a local upstream MCP server from a record of the server-template
         * catalogue (Job Runtime § Local Upstream MCP Servers): names the template reference, the instance id and the
         * process id. The process is no job, so it gets no job record and no job log.
         * <p>
         * The component is {@code UpstreamServerLauncher}.
         */
        public static final LogRecord UPSTREAM_SERVER_STARTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(42)
                .template("Upstream server '%s' started as instance '%s' (pid %s)")
                .build();

        /**
         * Logged once when an upstream server instance ended, whether by its owner, the idle timeout, the drain or
         * stop, or its stdin closing after a runtime crash; names the instance id and the template reference.
         * <p>
         * The component is {@code UpstreamServerInstance}.
         */
        public static final LogRecord UPSTREAM_SERVER_ENDED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(43)
                .template("Upstream server instance '%s' ended (template '%s')")
                .build();

        /**
         * Logged when the periodic sweep removes the body of a retired lesson after
         * {@code retention.retired_lesson_bodies_days}, keeping its front matter and its file; names the lesson and the
         * positive evidence the selection rested on (its recorded retirement).
         * <p>
         * The component is {@code RetiredLessonBodiesSweep}.
         */
        public static final LogRecord RETIRED_LESSON_BODY_REMOVED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(44)
                .template("Removed the body of retired lesson '%s' (%s)")
                .build();

        /**
         * Logged at the start of a worker whose project, or a project granted to it, holds ignored secret files: they
         * are the withheld list of its confinement, which the launcher does not take yet; names the worker's job and the paths, never a content.
         * <p>
         * The component is {@code JobConfinementComposer}.
         */
        public static final LogRecord WORKER_FILES_WITHHELD = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(45)
                .template("Ignored secret files listed for worker job '%s', not yet withheld by the launcher: %s")
                .build();

        /**
         * Logged when a project was released; names the project and the release instant.
         * <p>
         * The component is {@code Enrolments}.
         */
        public static final LogRecord PROJECT_RELEASED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(46)
                .template("Project '%s' released at %s")
                .build();

        /**
         * Logged at the start of a local upstream MCP server whose project holds ignored secret files: they are the
         * withheld list of its confinement, which the launcher does not take yet; names the instance and the paths,
         * never a content.
         * <p>
         * The component is {@code JobConfinementComposer}.
         */
        public static final LogRecord UPSTREAM_FILES_WITHHELD = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(47)
                .template("Ignored secret files listed for upstream server '%s', not yet withheld by the launcher: %s")
                .build();

        /**
         * Logged when a job is recorded {@code queued} at its start and waits; the parameters are the job id and what it
         * waits for. The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord JOB_HELD = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(48)
                .template("Job '%s' is queued at its start: %s")
                .build();

        /**
         * Logged when a working tree was created anew after the project script failed there; the parameter is the tree.
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord TREE_RENEWED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(49)
                .template("The working tree '%s' was created anew, because its setup failed")
                .build();
    }

    /** WARN level messages. */
    @UtilityClass
    public static final class WARN {

        /**
         * Logged when Vert.x created the socket under the process umask; the runtime restricts it right after the
         * bind.
         * <p>
         * The component is {@code SocketBinding} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord SOCKET_MODE_RESTRICTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(100)
                .template("Socket '%s' had mode %s after the bind and was set to 0600")
                .build();

        /**
         * Logged when another component registered a core tool name first.
         * <p>
         * The component is {@code CoreTools} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord CORE_TOOL_SHADOWED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(101)
                .template("Core tool '%s' not registered: the name is already registered")
                .build();

        /**
         * Logged when the web listener cannot bind its port (answered {@code web_listener_conflict}), for each
         * candidate port it rejects while choosing a port for port {@code 0}, or when it cannot close cleanly.
         * <p>
         * The component is {@code WebListener} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord WEB_LISTENER_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(102)
                .template("Web listener could not open on port %s: %s")
                .build();

        /**
         * Logged when a connection to the web listener fails before its first request, a failed TLS handshake
         * included; one line with the class and message of the failure and no stack trace, since a client can cause it
         * at will.
         * <p>
         * The component is {@code WebListener} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord WEB_LISTENER_CONNECTION_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(103)
                .template("Web listener on port %s: connection failed before a request (TLS handshake or connection setup): %s")
                .build();

        /**
         * Logged when {@code shutdown}/{@code exit} fails or the process does not end within the request timeout; the
         * process is then terminated.
         * <p>
         * The component is {@code LspClient}.
         */
        public static final LogRecord LSP_SHUTDOWN_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(105)
                .template("Language server (pid %s) did not end cleanly, terminating it: %s")
                .build();

        /**
         * Logged when a project path is refused by the workspace confinement ({@code PM-SEC-2}); names the outcome
         * code {@code path_traversal_rejected} and the reason of the refusal
         * ({@link de.planmarshall.core.store.ConfinementOutcome.Reason}), never the path.
         * <p>
         * The component is {@code WorkspaceConfinement}.
         */
        public static final LogRecord PROJECT_PATH_REFUSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(106)
                .template("Project path refused with outcome '%s': %s")
                .build();

        /**
         * Logged for each lease the stale lease sweep marks orphaned because the runtime that served it is no longer
         * alive; names the lease key, the lease store and the process id of the dead holder.
         * <p>
         * The component is {@code StaleLeaseSweep}.
         */
        public static final LogRecord LEASE_ORPHANED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(107)
                .template("Lease '%s' in '%s' orphaned: its holder (pid %s) is no longer alive")
                .build();

        /**
         * Logged when the bounded verification (startup step 4) finds the audit chain broken; names the reason by its
         * wire name ({@code link_broken}, {@code missing}, {@code reset}, {@code truncated} or {@code head_mismatch}),
         * the first broken line ({@code none} for every reason other than {@code link_broken}) and the diagnostic,
         * which names the file the line is counted in (current log, audit index or a rotated log), never a key or a
         * hash secret. The chain is not repaired, an {@code audit_chain_broken} record is handed to the audit sink, and
         * the start goes on.
         * <p>
         * The component is {@code StartupSequence}.
         */
        public static final LogRecord AUDIT_CHAIN_BROKEN = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(108)
                .template("Audit chain broken (reason '%s', first broken line %s): %s; the start goes on")
                .build();

        /**
         * Logged when a drain participant has not got quiet within the drain timeout (at once for a timeout of
         * {@code 0}); the drain then terminates what still runs.
         * <p>
         * The component is {@code RuntimeDrain}.
         */
        public static final LogRecord DRAIN_TIMEOUT_EXPIRED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(109)
                .template("Drain timeout of %s seconds expired, terminating what still runs")
                .build();

        /**
         * Logged when {@code drain_timeout_seconds} of {@code machine-config.json} is negative, not an integer or
         * larger than 3153600000 (100 years), or the file cannot be read or does not parse as one JSON object; names
         * the file, the reason and the default of {@code 600} seconds that applies instead.
         * <p>
         * The component is {@code DrainTimeout}.
         */
        public static final LogRecord DRAIN_TIMEOUT_INVALID = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(110)
                .template("drain_timeout_seconds in '%s' is invalid (%s), using the default of %s seconds")
                .build();

        /**
         * Logged when a call waited the project recovery wait (10 seconds) for the recovery of its project in vain;
         * the call is answered {@code runtime_recovering} and the recovery continues.
         * <p>
         * The component is {@code ProjectRecovery}.
         */
        public static final LogRecord PROJECT_RECOVERY_WAIT_EXPIRED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(111)
                .template("Recovery of project '%s' not finished within %s, answering runtime_recovering")
                .build();

        /**
         * Logged once per distinct relay version per runtime instance when the {@code PM-MCP-Relay-Version} header of
         * a relayed request names a version other than the runtime's; a {@code relay_version_mismatch} audit record is
         * handed over with it.
         * <p>
         * The component is {@code RelayVersionCheck}.
         */
        public static final LogRecord RELAY_VERSION_MISMATCH = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(112)
                .template("Relay version '%s' differs from runtime version '%s', recommended: pm-operator drain")
                .build();

        /**
         * Logged when the audit sink refuses the {@code audit_chain_broken} record of the bounded verification; names
         * the failure. The start goes on.
         * <p>
         * The component is {@code StartupSequence}.
         */
        public static final LogRecord AUDIT_CHAIN_BROKEN_NOT_RECORDED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(113)
                .template("Record of the broken audit chain not handed over to the audit sink: %s")
                .build();

        /**
         * Logged when a drain participant fails in a drain phase ({@code stopAdmitting}, {@code endIdle},
         * {@code awaitQuiet}, {@code terminateRemaining} or {@code close}), with a checked or an unchecked exception;
         * names the participant, the phase and the failure. The drain goes on, records the failure in its outcome, and
         * still removes the runtime files and releases the singleton lock.
         * <p>
         * The component is {@code RuntimeDrain}.
         */
        public static final LogRecord DRAIN_PARTICIPANT_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(114)
                .template("Drain participant '%s' failed in %s: %s")
                .build();

        /**
         * Logged when a step of the periodic sweep fails for a project, or throws instead of reporting its failure;
         * names the project id, the step and the reason. The run goes on with the other steps and projects.
         * <p>
         * The component is {@code PeriodicSweep}.
         */
        public static final LogRecord PERIODIC_SWEEP_STEP_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(115)
                .template("Periodic sweep of project '%s' failed in step '%s': %s")
                .build();

        /**
         * Logged when the enrolment check refuses a project's enrolment because it does not match its sidecar record;
         * names the project and the reason ({@code size or SHA-256 differs from the sidecar record},
         * {@code HMAC differs from the sidecar record}, {@code the integrity key does not exist},
         * {@code sidecar without its enrolment file}, {@code enrolment file without its sidecar}), never the key or an
         * HMAC. Only that project is blocked; an {@code enrolment_tampered} audit record follows.
         * <p>
         * The component is {@code EnrolmentCheck}.
         */
        public static final LogRecord ENROLMENT_TAMPERED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(116)
                .template("Enrolment of project '%s' refused with outcome 'enrolment_tampered': %s")
                .build();

        /**
         * Logged when a project's enrolment file or its sidecar fails a per-use check, in the enrolment check or in
         * the re-baseline ({@code accept-edit enrolment}) of the file; names the project and the reason (a symbolic
         * link, a foreign owner, a mode broader than {@code 0600}, a file replaced or changed while it was read). Only
         * that project is blocked, never the runtime start; an {@code enrolment_insecure} audit record follows in both
         * cases.
         * <p>
         * The component is {@code EnrolmentCheck}.
         */
        public static final LogRecord ENROLMENT_INSECURE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(117)
                .template("Enrolment of project '%s' refused with outcome 'enrolment_insecure': %s")
                .build();

        /**
         * Logged when {@code unenrol} is refused because the project has live work; names the project and every item
         * of it ({@code plan <plan_id>}, {@code epic <epic_id>}, {@code job <job_id>}). Nothing is removed; an
         * {@code unenrol_refused} audit record follows. The refusal is thrown even when that audit append fails; the
         * failure is attached to it.
         * <p>
         * The component is {@code Enrolments}.
         */
        public static final LogRecord UNENROL_REFUSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(118)
                .template("Unenrol of project '%s' refused with outcome 'scope_active', live work: %s")
                .build();

        /**
         * Logged when the owed audit record of an enrolment write that was started and not confirmed complete is
         * handed over: the mutation failed, or the process stopped before or after it took effect. The record is
         * handed over by a later enrolment operation of the project or {@code Enrolments.replayOwedAudit()} as outcome
         * {@code failed} with the reason {@code not_confirmed}; the message names the event, its transaction id and
         * the project. The record is never handed over as {@code succeeded}. The enrolment file and its sidecar show
         * what became of the write (Concepts § Store Integrity, Audit Records of a Store Change,
         * {@code doc/concepts/store-integrity.adoc#audit-delivery} of {@code plan-marshall-documentation}).
         * <p>
         * The component is {@code Enrolments}.
         */
        public static final LogRecord ENROLMENT_WRITE_NOT_CONFIRMED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(119)
                .template("Audit record '%s' of transaction '%s' for project '%s' handed over as not confirmed: "
                        + "the write did not complete or its completion was not recorded")
                .build();

        /**
         * Logged when the runtime refuses to sign or use an enrolment that violates the enrolment rules; only its
         * project is blocked. Logged for a refusal of {@code enrol} or the re-baseline by the enrolment policy (the
         * reasons name the vector and placeholder, the write path, or the environment name), nothing written, owed or
         * created; and for a refused strict read of the sidecar or the file in the enrolment check, with the reason
         * {@code <outcome code> in <file name>}, the refusal keeping its own outcome. An {@code enrolment_invalid}
         * audit record follows.
         * <p>
         * The component is {@code EnrolmentCheck}.
         */
        public static final LogRecord ENROLMENT_INVALID = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(120)
                .template("Enrolment of project '%s' refused with outcome 'enrolment_invalid': %s")
                .build();

        /**
         * Logged when the background pass of the recovery ({@code OwedEnrolmentAuditStep.unenrolledPass()}), which
         * hands over the audit records of projects that are no longer enrolled, meets an intent it cannot read or hand
         * over; names the failure, with the exception. The intent is kept and the records of the other projects are
         * handed over.
         * <p>
         * The component is {@code OwedEnrolmentAuditStep}.
         */
        public static final LogRecord ENROLMENT_AUDIT_REPLAY_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(121)
                .template("Replay of the owed audit records of unenrolled projects failed: %s")
                .build();

        /**
         * Logged once when the verify-not-resolve pipeline refuses a job; names the project, the refusal reason
         * ({@code not_enrolled}, {@code enrolment_invalid}, {@code path_traversal_rejected},
         * {@code executable_not_enrolled}, {@code executable_digest_mismatch}, {@code build_config_changed},
         * {@code argument_rejected} or {@code verb_not_supported}) and its detail with the changed paths of a changed
         * build configuration, never a value of the argument vector or a secret. A refusal of the enrolment that the
         * enrolment check has logged itself ({@code PM_RUNTIME-116}, {@code PM_RUNTIME-117}, {@code PM_RUNTIME-120} for
         * a refused strict read) is not logged again.
         * <p>
         * The component is {@code VerifyNotResolvePipeline}.
         */
        public static final LogRecord JOB_REFUSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(122)
                .template("Job of project '%s' refused with reason '%s': %s")
                .build();

        /**
         * Logged when the head {@code logs/audit.head} cannot be written after an append, because the enrolment
         * integrity key cannot be read or the head cannot be written; names the reason code of the key's failure,
         * {@code head_unwritable} (the head cannot be read or written), {@code head_unverifiable} (the head file exists
         * but does not parse or verify, so the damaged head stays and the next verification reports
         * {@code head_mismatch}), or {@code anchored_line_missing} (the log no longer holds the line the previous head
         * anchored, so the previous head stays and the next verification reports the truncation), never the key. The
         * record stays appended, and the next verification reports the head that does not match. Not logged while no
         * key exists (no enrolment yet).
         * <p>
         * The component is {@code AuditHead}.
         */
        public static final LogRecord AUDIT_HEAD_NOT_WRITTEN = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(123)
                .template("Audit head not written, the record stays appended: %s")
                .build();

        /**
         * Logged when a due rotation of the audit log cannot be carried out before its checkpoint is written (the log
         * or the index cannot be read, an intent file is unreadable, the checkpoint cannot be appended), or when a due
         * rotation is refused because the head does not vouch for the current log ({@code anchored_line_missing},
         * {@code head_unverifiable}), or because the due log is already entered in the audit index while records
         * follow its checkpoint (left by a torn tail written behind the checkpoint outside the audit trail's own
         * code); names the failure or the reason. The record is appended to the current log, and the next append
         * retries the rotation; a refused rotation is refused again until the cut or the damaged head is dealt with.
         * <p>
         * The components are {@code AuditHead} and {@code AuditRotation}.
         */
        public static final LogRecord AUDIT_ROTATION_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(124)
                .template("Audit log rotation not carried out, the log goes on: %s")
                .build();

        /**
         * Logged when a rotation has written its checkpoint but its index entry or the rename fails, or when a pending
         * rotation is not completed because its checkpoint does not verify under the integrity key or the key cannot
         * be read ({@code checkpoint_unverifiable}); names the failure or the reason. The record is not appended (the
         * producer keeps what it owes, as for any refusal of the audit sink), and the next append completes the
         * pending rotation with exactly one index entry once its checkpoint verifies.
         * <p>
         * The components are {@code AuditHead} and {@code AuditRotation}.
         */
        public static final LogRecord AUDIT_ROTATION_PENDING = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(125)
                .template("Audit log rotation pending after its checkpoint, the record is not appended: %s")
                .build();

        /**
         * Logged when the recorded OS store ({@code keychain} or {@code secret-service}) is unavailable for an
         * operation, at start or later; names the store and the cause. A read fails with
         * {@code credential_store_unavailable}, a write with {@code credential_store_locked}, and nothing is written to
         * the file store in its place. Identifier {@code 104}, the record of the removed file-store fallback, is not
         * reused.
         * <p>
         * The component is {@code CredentialStoreChoice}.
         */
        public static final LogRecord RECORDED_OS_STORE_UNAVAILABLE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(128)
                .template("Recorded credential store '%s' unavailable, no other store serves: %s")
                .build();

        /**
         * Logged when an unenrolment cannot record its instant in the project store's identity record because that
         * record is unreadable; names the refusal. The enrolment is removed all the same, because the store's identity
         * is no part of the enrolment and a broken one is the operator's to repair; the store is then not yet a
         * cleanup item of the unenrolment, and the next successful unenrolment records it.
         * <p>
         * The component is {@code Enrolments}.
         */
        public static final LogRecord UNENROL_STORE_NOT_MARKED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(166)
                .template("Unenrolment could not mark the project store, its identity record is unreadable: %s")
                .build();

        /**
         * Logged when an enrolment, or the release that writes into it, cannot roll the open journal of the project's
         * workspace forward before it begins; names the project and the cause. The enrolment is written all the same,
         * because the start recovers enrolled projects only and a refusal would keep the project out for good; the
         * journal is left in place. An enrolment that begins this way records no instant, so no grant of the project
         * counts until the journal is settled and the project is enrolled again.
         * <p>
         * The component is {@code Enrolments}.
         */
        public static final LogRecord ENROL_JOURNAL_NOT_RECOVERED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(175)
                .template("Enrolment of '%s' written beside a workspace journal that was not rolled forward: %s")
                .build();

        /**
         * Logged when a move between the credential stores fails before the switch: a copy, a read-back or the
         * verification of a sidecar under the moved integrity key failed. The copies are deleted from the target while
         * the old store is recorded, so the clean-up never deletes from the recorded store, and the old store is
         * untouched. Names both stores, what became of the copies and of the record ({@code the copies were removed
         * from '<to>' and '<from>' stays recorded}, the record deleted; {@code the copies could not all be removed from
         * '<to>' and '<from>' stays recorded; the record is kept, so the next start removes them and moves again}, the
         * failure of the removal added to the cause; {@code the recorded store cannot be read, so the copies stay in
         * '<to>'; the record is kept, so the next start resumes the move once it reads again}; or {@code '<to>' is
         * recorded, so the copies stay in '<to>', '<from>' keeps every entry and the record is deleted}) and the cause,
         * with the exception, never a secret. The move then fails with {@code credential_store_failed}.
         * <p>
         * The component is {@code CredentialStoreMove}.
         */
        public static final LogRecord CREDENTIAL_STORE_MOVE_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(129)
                .template("Credential store move from '%s' to '%s' failed before the switch, %s: %s")
                .build();

        /**
         * Logged when a member of a job's process group still lived at the end of the termination grace period (5
         * seconds) after {@code SIGTERM}, also when only descendants of the job remained, and the group was sent
         * {@code SIGKILL}; names the job id, the process group and the cause of the termination ({@code ENGINE_CANCEL},
         * {@code PAUSE_NOW}, {@code SUPERVISOR_END}, {@code BUDGET_EXPIRED} or {@code DRAIN}). The fate follows from the
         * cause, not from the signal.
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord JOB_TERMINATION_ESCALATED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(130)
                .template("Job '%s' outlived the grace period after SIGTERM, process group %s sent SIGKILL (cause '%s')")
                .build();

        /**
         * Logged when the launcher {@code pm-exec} of a job cannot be started (missing from {@code <PM_MCP_HOME>/bin},
         * not executable, or its job log cannot be created), with the exception, or when the launch of a verified job
         * cannot be composed (for example an environment the operating system refuses), before the exception is
         * passed on to the caller of the start; names the job id and the reason. The job had no process and is settled
         * by row 10 as the launcher's exit {@code 127} ({@code failed}, {@code failed_unparsed} for a build job), unless
         * a cancel was answered {@code true} before the settlement closed the job's cancel door, whose cause then
         * decides it ({@code cancelled}, row 2; a cancel after the door closed is answered {@code false}).
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord JOB_LAUNCHER_NOT_STARTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(131)
                .template("Launcher of job '%s' not started, the job had no process: %s")
                .build();

        /**
         * Logged when the termination protocol fails with an exception (a PID it refuses, or a signal call that
         * failed) for a job whose end the runner has not observed: a job whose post-spawn record could not be written,
         * or whose waiting thread failed before it saw the end of the process; names the job id and the reason, with
         * the exception. The process is destroyed through its process handle, so it is never left running, and the job
         * is settled from what the runner observed; the failure is not passed on, so it does not replace the failure
         * the settlement follows.
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord JOB_TERMINATION_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(132)
                .template("Termination of job '%s' failed, its process is destroyed through its handle: %s")
                .build();

        /**
         * Logged when the first recording of a credential store fails before the switch; names the store being
         * recorded, the other store (the one the key is deleted from), what became of the copy and of the record
         * (nothing was recorded and the other store keeps the key; or the copy could not be removed, so the record is
         * kept and the next start removes it and records again), and the reason. Never names a key or a credential
         * value.
         * <p>
         * The component is {@code CredentialStoreChoice}.
         */
        public static final LogRecord CREDENTIAL_STORE_FIRST_RECORDING_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(133)
                .template("First recording of credential store '%s' from '%s' failed, %s: %s")
                .build();

        /**
         * Logged when one of the two stores cannot be read while the first recording reconciles the integrity key, an
         * OS store in a transient outage say; names the store and the reason. The store then counts as holding no
         * key: where it is the store being recorded and the other store holds a key the recording is refused, and
         * where it is the other store the key it holds, if any, stays there.
         * <p>
         * The component is {@code CredentialStoreChoice}.
         */
        public static final LogRecord CREDENTIAL_STORE_UNREADABLE_WHILE_RECORDING = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(134)
                .template("Credential store '%s' cannot be read while a store is recorded, taken as holding no integrity key: %s")
                .build();

        /**
         * Logged when a restore fails. A failure before the kept pair is dropped (the unit cannot be read, written
         * back or removed, or the marker cannot be deleted) leaves the pair for the next start, which tries the
         * restore again; when only the copy cannot be dropped, or the restored unit cannot be loaded after the drop,
         * no later start retries it. Names the unit file and the failure; {@code install} reports the restore's failure
         * suppressed under the load's failure.
         * <p>
         * The component is {@code ServiceUnitInstaller}.
         */
        public static final LogRecord SERVICE_UNIT_RESTORE_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(135)
                .template("Service unit '%s' could not be restored: %s")
                .build();

        /**
         * Logged when the marker or the kept copy of a reinstall cannot be deleted after the new unit was loaded;
         * names the unit file and the failure. The install stays a success. When the marker stays, the next start
         * treats the reinstall as unfinished: it restores the kept unit, or removes the unit file when the reinstall
         * kept none. When only the copy stays, the next start does nothing and the next install overwrites the copy.
         * <p>
         * The component is {@code ServiceUnitInstaller}.
         */
        public static final LogRecord SERVICE_UNIT_KEPT_NOT_DROPPED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(136)
                .template("The kept state of service unit '%s' could not be removed after a successful load: %s")
                .build();

        /**
         * Logged when the security audit record of a descendant that outlived the sweep of a probe's process tree
         * ({@code job_descendant_survived}) or of a group that outlived its {@code SIGKILL} ({@code process_survived})
         * cannot be written; names the job and the failure. The sweep has sent its
         * signals and the job is settled regardless.
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord JOB_DESCENDANT_AUDIT_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(137)
                .template("A surviving process of job '%s' could not be audited: %s")
                .build();

        /**
         * Logged when the sweep of a job's remembered descendants fails (a signal call or a process-table read that
         * throws); names the job and the failure. The sweep is not retried and the job is settled regardless, so a
         * failing sweep never blocks the settlement.
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord JOB_DESCENDANT_SWEEP_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(138)
                .template("The descendant sweep of job '%s' failed, the job is settled without it: %s")
                .build();

        /**
         * Logged when a worker launch is refused before its spawn: names the harness, the refusal reason
         * ({@code harness_not_enrolled}, {@code harness_update_unverified}, {@code harness_version_unsupported},
         * {@code harness_tampered}, {@code harness_store_unreadable}), the detail and the act that resolves it. The
         * refusal counts as a start failure of the role on that harness; a tampered store also writes the
         * {@code security} record {@code enrolment_tampered}.
         * <p>
         * The component is {@code HarnessVerifier}.
         */
        public static final LogRecord WORKER_LAUNCH_REFUSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(139)
                .template("Launch of a worker of harness '%s' refused '%s': %s; resolve it by: %s")
                .build();

        /**
         * Logged when the start-failure guard counted a failed start of a role on a harness: a worker that exited
         * before its first call, or a launch refused before its spawn. Names the role, the harness, the consecutive
         * failure number and the harness's own error text, bounded and redacted like every job log.
         * <p>
         * The component is {@code StartFailureGuard}.
         */
        public static final LogRecord WORKER_START_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(140)
                .template("Start of a worker of role '%s' on harness '%s' failed (consecutive failure %s): %s")
                .build();

        /**
         * Logged when the start-failure guard holds, so the supervisor starts no worker of the role on that harness
         * and the role's queued and new tasks close {@code lost} with the reason {@code role_unavailable}; names the
         * role, the harness and the failures it counted. The guard clears when the role's configuration changes or the
         * harness is enrolled again.
         * <p>
         * The component is {@code StartFailureGuard}.
         */
        public static final LogRecord WORKER_START_GUARD_HELD = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(141)
                .template("Start-failure guard of role '%s' on harness '%s' holds after %s consecutive failures")
                .build();

        /**
         * Logged when a process of a worker's recorded process tree runs an enrolled harness executable or the
         * operator binary {@code pm-operator}, compared by path and digest: names the worker generation, the role, the
         * executable and its digest, never a command line. The fixed action is {@code restart}; the
         * {@code agent_started} security audit record is the task protocol's.
         * <p>
         * The component is {@code AgentStartedDetector}.
         */
        public static final LogRecord AGENT_STARTED_DETECTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(142)
                .template("Agent started in the process tree of worker generation '%s' of role '%s': '%s' (%s)")
                .build();

        /**
         * Logged when a task on an endpoint harness ends without a valid answer — an answer that does not validate, a
         * refusal text, an HTTP error or a timeout: names the model, the endpoint and the reason, never the task text.
         * The task's own rules then apply, so a screening leaves its sources unscreened.
         * <p>
         * The component is {@code EndpointHarness}.
         */
        public static final LogRecord ENDPOINT_ATTEMPT_ENDED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(143)
                .template("The task of model '%s' on the endpoint '%s' ended: %s")
                .build();

        /**
         * Logged when an endpoint does not answer its readiness check, before it is used: names the endpoint and the
         * readiness path it asked. An endpoint that does not answer it counts as a start failure.
         * <p>
         * The component is {@code EndpointHarness}.
         */
        public static final LogRecord ENDPOINT_NOT_READY = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(144)
                .template("The endpoint '%s' did not answer its readiness check at '%s'")
                .build();

        /**
         * Logged when a provider failed at least one check of {@code providers.verify}: names the provider and the
         * message keys of the failed check lines, never the credential. A failed provider is recorded only on the
         * operator's word, and then as not available.
         * <p>
         * The component is {@code ProviderVerification}.
         */
        public static final LogRecord PROVIDER_VERIFICATION_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(145)
                .template("Provider '%s' failed its verification: %s")
                .build();

        /**
         * Logged when {@code store.move} failed: names the failure, which the aspect reports as
         * {@code credential_store_failed}. A failure after the switch leaves the target store recorded, because an entry
         * cannot be deleted from the old store after the switch, which the next start completes; no entry or secret is
         * named.
         * <p>
         * The component is {@code CredentialStoreAspect}.
         */
        public static final LogRecord CREDENTIAL_STORE_ASPECT_MOVE_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(146)
                .template("The credential store move of the aspect failed: %s")
                .build();

        /**
         * Logged when a project's git metadata differs from its baseline (PM-WATCH-JOB-48): names the project, the point
         * of the comparison ({@code worker_end} or {@code git_job}) and how many parts differ, never a part's contents.
         * A difference at a worker's end is recorded, audited and reported; a difference before a {@code git} job
         * refuses that job with {@code git_metadata_changed}.
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord GIT_METADATA_CHANGED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(147)
                .template("Git metadata of project '%s' changed at %s: %s part(s) differ")
                .build();

        /**
         * Logged when the security audit record or the change sink of a git metadata difference failed: names the
         * project and the failure, never a part's contents. The refusal of the job still stands.
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord GIT_METADATA_CHANGE_NOT_REPORTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(148)
                .template("The git metadata change of project '%s' could not be reported: %s")
                .build();

        /**
         * Logged when one generation's step of a supervision pass fails: the failure is that generation's, and the
         * later generations and the idle yield still run. Names the generation and the failure, never a store content.
         * <p>
         * The component is {@code SupervisionPass} of the worker package.
         */
        public static final LogRecord WORKER_ADVANCE_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(149)
                .template("The supervision pass could not advance generation '%s': %s")
                .build();

        /**
         * Logged when the idle yield of a supervision pass fails: the yield is reported instead of replacing the
         * failure of a generation's step that is still in flight.
         * <p>
         * The component is {@code SupervisionPass} of the worker package.
         */
        public static final LogRecord WORKER_IDLE_YIELD_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(150)
                .template("The idle yield of the supervision pass failed: %s")
                .build();

        /**
         * Logged when the worker block of a settled record cannot be read: the settlement leaves a block the codec
         * refuses as it is, so the fate stays durable, and the end is completed without the terminal state the block
         * would carry instead of failing on every pass.
         * <p>
         * The component is {@code WorkerEnding} of the worker package.
         */
        public static final LogRecord WORKER_TERMINAL_STATE_UNREADABLE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(151)
                .template("The terminal worker state of generation '%s' cannot be read: %s")
                .build();

        /**
         * Logged when a holding generation reaches its token budget and the facts of its leased task cannot be read:
         * the hold-ended notification would name no attempt, so it is not sent, and the generation is still recycled,
         * because the end path must not wait for a task record the protocol may never supply. The task is left
         * awaiting its answer under the recycled worker, which this record makes visible.
         * <p>
         * The component is {@code WorkerRecycling} of the worker package.
         */
        public static final LogRecord HOLD_ENDED_TASK_UNREADABLE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(152)
                .template("The facts of the held task '%s' of generation '%s' cannot be read: the hold ends "
                        + "without the notification")
                .build();

        /**
         * Logged when the git metadata of a project is not fully composable: a symlinked path was refused or a worktree
         * record was skipped, so the read-only set a worker receives is smaller than the metadata it must not write.
         * The record names the project root and the counts, never the paths of the refused and the skipped records; the
         * launch continues with the paths that were read, and the git-metadata digest and guard cover what the read-only
         * set does not.
         * <p>
         * The component is {@code JobConfinementComposer} of the job package.
         */
        public static final LogRecord GIT_METADATA_PATHS_INCOMPLETE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(153)
                .template("The git metadata of '%s' is only partly composable: %d refused path(s), %d skipped "
                        + "record(s); %d path(s) are read-only for the worker")
                .build();

        /**
         * Logged when a grading run cannot release the worktree it took for an item: the checkout stays, and the answer
         * the item gave is kept, because the run measured the item either way.
         * <p>
         * The component is {@code WorkerGradingHarness} of the worker package.
         */
        public static final LogRecord WORKTREE_RELEASE_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(154)
                .template("The item worktree '%s' could not be released: %s")
                .build();

        /**
         * Logged when a grading run cannot end a worker it holds: the end is reported and never replaces the grading
         * outcome the engine is about to write, and the worker's checkout is still released.
         * <p>
         * The component is {@code WorkerGradingHarness} of the worker package.
         */
        public static final LogRecord GRADING_RUN_CLOSE_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(155)
                .template("The grading run could not end a worker: %s")
                .build();

        /**
         * Logged when a heartbeat of the runtime's self-watch is older than the heartbeat threshold and its episode has
         * not been dumped yet: one thread dump of the runtime per late episode, naming the heartbeat, the age since its
         * last stamp, its last sweep touch or its registration, the thread of the last stamp, the gap percentiles and
         * the stack of every platform thread. Nothing is stopped or restarted.
         * <p>
         * The component is {@code RuntimeSelfWatch} of the runtime start package.
         */
        public static final LogRecord SELF_WATCH_HEARTBEAT_LATE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(156)
                .template("The heartbeat '%s' is late: its last stamp, a sweep touch or its registration is %s ms ago; "
                        + "the thread of the last stamp, if any: %s; gaps p50 %s ms, p95 %s ms, p99 %s ms over %s "
                        + "gap(s); thread dump:%s")
                .build();

        /**
         * Logged when one check of the self-watch fails while reading a heartbeat, rendering the thread dump or
         * handing the record to the log, with one of the three runtime exceptions the check names; the failure is
         * named and the watchdog checks again at the next tick, so such a failed check does not end the watchdog.
         * <p>
         * The component is {@code RuntimeSelfWatch} of the runtime start package.
         */
        public static final LogRecord SELF_WATCH_CHECK_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(157)
                .template("The self-watch check failed, the next tick checks again: %s")
                .build();

        /**
         * Logged when a worker's read or write set leaves out an entry: the entry is the home, a credential location, a
         * path that overlaps the runtime base directory, a write path of a writer that equals or contains the project
         * root or leads, inside the project, to a place outside the writer's worktree, or another refused grant, and the worker runs without it. The log names
         * the job and the refused paths; the worker's activity entry that names it is owed with the activity journal's
         * producer.
         * <p>
         * The component is {@code JobConfinementComposer} of the job package, composing the read and write sets of
         * {@code WorkerReadSet}.
         */
        public static final LogRecord WORKER_READ_SET_ENTRY_REFUSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(158)
                .template("The read or write set of job '%s' leaves out the refused path(s) %s")
                .build();

        /**
         * Logged when the runtime's own file-change observation cannot run {@code git status} in the worker's worktree
         * (the process cannot be started, or the output cannot be read); names the failure. That observation is
         * skipped and the worker is not held; the next observation after a {@code tool_result} tries again.
         * <p>
         * The component is {@code GitWorkTreeStatus}.
         */
        public static final LogRecord OBSERVATION_GIT_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(159)
                .template("The file-change observation could not run git, no observation was taken: %s")
                .build();

        /**
         * Logged once per work tree when the file-change observation is unavailable for a take: the git metadata check
         * refused, git exited non-zero, answered outside its bound or produced more output than the observation admits.
         * A refused take no longer disables the attempt, so the next take retries; naming it once keeps a dead
         * observation visible without a line per {@code tool_result}.
         * <p>
         * The component is {@code GitWorkTreeStatus}.
         */
        public static final LogRecord OBSERVATION_UNAVAILABLE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(160)
                .template("The file-change observation is unavailable for '%s', no observation was taken: %s")
                .build();

        /**
         * Logged once per attempt when the file-change observation has no baseline and the pump therefore reads the log
         * without the runtime's own {@code file_changed} entries: the activity entries, the model decision and the
         * {@code repeating}, {@code no_progress} and {@code edit_churn} signals keep being evaluated, so a persistently
         * failing take no longer blinds the supervision of the attempt; only the file-change signals are off until a
         * take succeeds. Names the task.
         * <p>
         * The component is {@code WorkerActivityPump}.
         */
        public static final LogRecord OBSERVATION_WITHOUT_BASELINE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(161)
                .template("The file-change observation has no baseline for '%s'; the log is read and its file-change signals are off")
                .build();

        /**
         * Logged when a project's git-metadata baseline cannot be read, written or locked: names the project, the step
         * ({@code read}, {@code written} or {@code locked}) and the failure, never a part's contents. A storage fault is
         * not tampering: the project is held fail-closed either way, and this record is what lets the operator tell a
         * full disk or a torn document from a worker's write.
         * <p>
         * The component is {@code GitMetadataGuard} of the job package.
         */
        public static final LogRecord GIT_METADATA_STORAGE_FAULT = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(162)
                .template("The git metadata baseline of project '%s' could not be %s: %s")
                .build();

        /**
         * Logged when a seam the assembly implements throws while the worker adapter reads a stage's measured facts: the
         * stream reader or the relay observer. The cause is logged so an operator sees why the stage failed; the stage
         * itself then fails on the missing measure and the run continues. Names the stage the seam was read for.
         * <p>
         * The component is {@code StageWorkerJobs}.
         */
        public static final LogRecord STAGE_MEASURE_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(163)
                .template("The measured facts of stage '%s' could not be read")
                .build();

        /**
         * Logged when the isolation stage's cleanup does not enter a job root: the worker replaced a component between
         * the workspace root and the job root with a link — removed as the link, its target never entered — or with
         * something that is no longer a directory, which is left alone. Names the component; the stage's results are
         * kept, because the cleanup reports instead of throwing.
         * <p>
         * The component is {@code IsolationStage}.
         */
        public static final LogRecord ISOLATION_CLEANUP_NOT_ANCHORED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(164)
                .template("The isolation cleanup did not enter the replaced component '%s'")
                .build();

        /**
         * Logged when the first job of the {@code resumability} stage returned a session id that is no plain token: the
         * id never reaches the harness's argument vector and the resume form stays unmeasured. Names the id's length,
         * never the id, because the id is the harness's untrusted text.
         * <p>
         * The component is {@code ResumabilityStage}.
         */
        public static final LogRecord RESUME_SESSION_ID_REFUSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(165)
                .template("The session id of the first job is no plain token (%s characters), the resume stays unmeasured")
                .build();

        /**
         * Logged when handing the {@code plan.hold_released} report of a released hold to the report sink failed. For
         * a non-stalled hold the report stays pending and is retried on the next act; a stalled hold's detector
         * reports the release again. Names the scope and the failure's message.
         * <p>
         * The component is {@code HoldActs}.
         */
        public static final LogRecord HOLD_RELEASE_REPORT_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(167)
                .template("The plan.hold_released report of scope '%s' could not be handed over: %s")
                .build();

        /**
         * Logged when handing a {@code decision.closed_elsewhere} report of an accepted answer to the report sink
         * failed, with the question id and the failure; one failure does not stop the reports of the answer's other
         * questions, and the closing itself is already committed in the stores.
         * <p>
         * The component is {@code DecisionAnswerEndpoint}.
         */
        public static final LogRecord DECISION_CLOSING_REPORT_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(168)
                .template("The decision.closed_elsewhere report of question '%s' could not be handed over: %s")
                .build();

        /**
         * Logged by the runner for every settlement step it skipped after an earlier step failed; names the job and
         * the skipped step. The report's skipped steps are thus consumed instead of silent.
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord JOB_SETTLEMENT_STEP_SKIPPED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(169)
                .template("Settlement of job '%s' skipped step '%s' after an earlier step failed")
                .build();

        /**
         * Logged when the credential store fails while the kit reads the credential of a source's origin; names the
         * origin ({@code scheme://host[:port]}, never user information) and the store's reason code, never a secret.
         * The fetch or the lookup that asked ends refused without a request, because a store that fails does not say
         * that the origin has no credential.
         * <p>
         * The component is {@code SourceCredential}.
         */
        public static final LogRecord KIT_CREDENTIAL_STORE_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(171)
                .template("The credential store failed for the kit source origin '%s': %s")
                .build();
        /**
         * Logged when an access outside the project finds no grant and is held for the operator; names the needed
         * access, the target (the project id, the organisation or the repository), the plan or the pending entry that
         * asked, and the reason {@code grant_missing} of the condition {@code precondition_unmet}.
         * <p>
         * The component is {@code AccessGrantCheck}.
         */
        public static final LogRecord ACCESS_WITHOUT_GRANT_HELD = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(172)
                .template("No grant of %s access to '%s' for '%s', the access is held: %s")
                .build();

        /**
         * Logged when a grant store cannot be decided on (its digest sidecar or the plan's status is unreadable,
         * the store is reached through a symbolic link, or it holds grants and names no enrolment in force) and
         * therefore grants nothing; names the scope that asked and the cause.
         * <p>
         * The component is {@code AccessGrantCheck}.
         */
        public static final LogRecord GRANT_STORE_NOT_DECIDABLE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(173)
                .template("Grant stores of '%s' cannot be decided on and grant nothing: %s")
                .build();

        /**
         * Logged at every worker start of a runner that was built without a {@code WithheldFilesPort}: the ignored
         * secret files of the project are not listed, so the worker's confinement holds none; names the worker's
         * job.
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord WITHHELD_FILES_NOT_LISTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(174)
                .template("No listing of ignored secret files is wired, worker job '%s' has none listed")
                .build();

        /**
         * Logged when the removal of the decoys of a harness verification finds the decoy user instruction file
         * changed: the file is the operator's from then on, so it stays, and the runtime forgets it; names the file.
         * It may still hold the text of the decoy, which says of itself that it may be deleted.
         * <p>
         * The component is {@code DecoyPlacement}.
         */
        public static final LogRecord DECOY_INSTRUCTION_KEPT = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(176)
                .template("The decoy instruction file '%s' was changed during the verification and stays in place")
                .build();

        /**
         * Logged when the queued tasks of a role whose start-failure guard holds could not be closed; the next start of
         * the role on that harness tries again; names the role, the harness and the cause.
         * <p>
         * The component is {@code StartFailureGuard}.
         */
        public static final LogRecord WORKER_TASKS_NOT_CLOSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(177)
                .template("Tasks of role '%s' on harness '%s' are not closed yet, the next start tries again: %s")
                .build();

        /**
         * Logged when a worker took its next task while neither its log nor the length of it could be read, so the
         * lines written around that hand-over are given to neither task, and when the attempt of a task was never begun,
         * so its lines have no attempt to lie under; names their number and the two tasks, never a line.
         * <p>
         * The component is {@code WorkerActivityPump}.
         */
        public static final LogRecord WORKER_LINES_NOT_ATTRIBUTABLE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(178)
                .template("%s lines of a worker belong to no task, written between task '%s' and task '%s'")
                .build();

        /**
         * Logged when the queue record of a worker's task cannot be read while the workers of an epic are ended, so it
         * is unknown whether the worker serves the epic; names the generation and the task. The worker is left as it
         * is.
         * <p>
         * The component is {@code PlanWorkerEnding}.
         */
        public static final LogRecord WORKER_SCOPE_UNREADABLE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(179)
                .template("Worker '%s' left running, the record of its task '%s' cannot be read")
                .build();

        /**
         * Logged when a recorded release could not end everything of its project; names the project and what is left
         * with the reason of each. The release stays open and is taken up again by its next call.
         * <p>
         * The component is {@code ProjectRelease}.
         */
        public static final LogRecord RELEASE_INCOMPLETE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(180)
                .template("Release of '%s' is recorded, but this did not end: %s")
                .build();

        /**
         * Logged when an enrolment or a re-baseline is refused because another active project holds the letters pair of
         * its identity mark; names the project and the refusal with the holder and the free pairs. Nothing of it was
         * written.
         * <p>
         * The component is {@code Enrolments}.
         */
        public static final LogRecord ENROLMENT_MARK_IN_USE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(181)
                .template("Enrolment of '%s' refused, its identity mark is in use: %s")
                .build();

        /**
         * Logged when the end listener of a worker generation fails: the end of the generation completes all the same,
         * and the listener is not called a second time for it; names the generation and the fault.
         * <p>
         * The component is {@code WorkerEnding} of the worker package.
         */
        public static final LogRecord WORKER_END_LISTENER_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(182)
                .template("The end listener of worker generation '%s' failed: %s")
                .build();

        /**
         * Logged when a listener of a worktree removal fails: the removal stands and the other listeners are still
         * called; names the worktree and the fault.
         * <p>
         * The component is {@code WorktreeRemovals} of the workspace package.
         */
        public static final LogRecord WORKTREE_REMOVAL_LISTENER_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(183)
                .template("A listener of the removal of worktree '%s' failed: %s")
                .build();

        /**
         * Logged at every start of a local upstream MCP server by a launcher that was built without a
         * {@code WithheldFilesPort}: the ignored secret files of the project are not listed, so the server's
         * confinement holds none; names the instance.
         * <p>
         * The component is {@code UpstreamServerLauncher} of the upstream package.
         */
        public static final LogRecord UPSTREAM_WITHHELD_FILES_NOT_LISTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(184)
                .template("No listing of ignored secret files is wired, upstream server '%s' has none listed")
                .build();

        /**
         * A local upstream MCP server whose termination signal was refused when its owner ended: it keeps running
         * without an owner until a later end or the drain. Logged by {@code UpstreamServerRegistry} with the instance
         * id and the owner's type and id.
         */
        public static final LogRecord UPSTREAM_SERVER_OUTLIVES_OWNER = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(185)
                .template("Upstream server '%s' did not end with its owner %s '%s': the signal was refused")
                .build();

        /**
         * The task of a refused {@code zero_tool} start could not be closed as {@code role_unavailable}: the task
         * store or its lock refused the close. The task stays owed and the next start of the supervisor closes it.
         * Logged by {@code WorkerSupervisor} with the task, the role, the harness and the cause.
         */
        public static final LogRecord WORKER_REFUSED_TASK_NOT_CLOSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(186)
                .template("Task '%s' of a refused start of role '%s' on harness '%s' is not closed yet, the next start tries again: %s")
                .build();

        /**
         * The process of a local upstream MCP server exited, a member of its process group still lives and the
         * termination signal to the group was refused: the streams and the egress proxy of the instance are closed,
         * the instance stays tracked and the drain ends the group. Logged once per instance by
         * {@code UpstreamServerInstance} with the instance id and the template reference.
         */
        public static final LogRecord UPSTREAM_SERVER_GROUP_OUTLIVES_LEADER = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(187)
                .template("Upstream server '%s' of template '%s' exited, its process group lives on: the signal was refused")
                .build();

        /**
         * The end of one local upstream MCP server failed: a runtime fault of the signalling primitive or of the
         * proxy's close, or a {@code SIGKILL} the kernel refused. Logged with the cause, the instance id and the
         * pass that ended it: by {@code UpstreamServerRegistry} for a pass over several instances
         * ({@code owner end}, {@code drain}, {@code forced end}, {@code stop}), which ends the other instances all
         * the same, and for a process that became no instance ({@code failed start}); by
         * {@code UpstreamServerInstance} for its own idle end ({@code idle timeout}) and for the group a leader
         * left that exited by itself ({@code process exit}).
         */
        public static final LogRecord UPSTREAM_SERVER_END_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(188)
                .template("The end of upstream server '%s' failed during '%s'")
                .build();

        /**
         * Logged when a process group still exists after its {@code SIGKILL} and the kill settle bound, or after a
         * signal the kernel refused: names the job, the process-group id and the working tree, {@code none} for a job
         * outside a tree. The job is settled all the same; its tree stays occupied until the group is gone, and a job
         * that would work in it or remove it is refused with {@code tree_occupied}. The security audit record is
         * {@code process_survived}. A process that ends by no signal waits for the kernel: look for a network mount
         * that hangs or a disk that fails.
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord JOB_PROCESS_SURVIVED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(189)
                .template("Job '%s' was settled while its process group %s still lives; occupied working tree: %s")
                .build();

        /**
         * Logged when a held job could not be examined, recorded or started at its admission; the parameters are the job
         * id and the failure. A job whose record is still {@code queued} is asked again at the next pass. The component is
         * {@code SubprocessJobRunner}.
         */
        public static final LogRecord HELD_JOB_NOT_ADMITTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(190)
                .template("Held job '%s' could not be admitted: %s")
                .build();

        /**
         * Logged when a job ends {@code failed} without a process because its working tree could not be prepared; the
         * parameters are the job id, the id of the job that prepared the tree and the fate of that job. The component is
         * {@code SubprocessJobRunner}.
         */
        public static final LogRecord TREE_NOT_PREPARED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(191)
                .template("Job '%s' failed without a start: the preparation '%s' of its working tree ended %s")
                .build();

        /**
         * Logged when a job or a worker is refused in a linked worktree because git cannot say whether the project's
         * script of the kind {@code tree_setup} is due there; the parameters are the tree and the reason. The component
         * is {@code TreeRequirements}.
         */
        public static final LogRecord TREE_NOT_READ = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(192)
                .template("Nothing starts in the working tree '%s': its state cannot be read: %s")
                .build();

        /**
         * Logged when a working tree could not be created anew after the project script failed there; the parameters are
         * the tree and the reason. The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord TREE_NOT_RENEWED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(193)
                .template("The working tree '%s' could not be created anew: %s")
                .build();

        /**
         * Logged when the project script that sets a new tree up is not run because somebody works in the tree or may
         * have worked there, or because the commit of the tree has no file at the enrolled path; the parameters are the
         * tree and what says so. The component is {@code TreeSetup}.
         */
        public static final LogRecord TREE_NOT_SET_UP = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(194)
                .template("The script tree_setup does not run in '%s': %s")
                .build();

        /**
         * Logged when a working tree in which the project script failed is moved aside and not deleted, because its files
         * may be somebody's; the parameters are the tree and where its files are now. The causes: a file git does not
         * track or does not look at that no job of the setup wrote, a change after the last of these jobs, a job record
         * that does not say when its job ran, a clock that stands before the end of the last job, a file that cannot be
         * read, and a deletion that failed halfway. It is logged once more with the place in the checkout when a tree that
         * was copied to another file system could not be deleted there or was changed there since: that is the rest, and
         * the whole tree is where the record before names it. The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord TREE_SET_ASIDE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(195)
                .template("The files of the working tree '%s' may be somebody's work and are now in '%s'")
                .build();

        /**
         * Logged when the listener of the drain could not be told of a changed running list; the list stays
         * unannounced and is told again on a later poll, and the watcher continues. Names the fault.
         * <p>
         * The component is {@code RuntimeDrain}.
         */
        public static final LogRecord RUNNING_LIST_ANNOUNCEMENT_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(196)
                .template("Announcing a changed running list failed; it is announced again on a later poll: %s")
                .build();

        /**
         * Logged when a drain participant's {@code running()} throws while its running work is read, for the first
         * read, the watcher or the draining status; names the participant and the failure. The participant counts as
         * one that cannot be read: the list is incomplete, and every phase of the drain still runs for it and the
         * others.
         * <p>
         * The component is {@code RuntimeDrain}.
         */
        public static final LogRecord DRAIN_PARTICIPANT_UNREADABLE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(197)
                .template("Running work of drain participant '%s' cannot be read: %s")
                .build();

        /**
         * Logged when a worker ended at the usage limit of its harness's account, so no worker of the role starts on
         * that harness with the same configuration until the reset time the harness reported, and when a later reset
         * renews the hold.
         * <ul>
         *   <li>{@code %s} - the held role</li>
         *   <li>{@code %s} - the harness id of the harness</li>
         *   <li>{@code %s} - the reset time</li>
         *   <li>{@code %s} - the bounded, redacted last lines of the worker that reported the limit</li>
         * </ul>
         */
        public static final LogRecord WORKER_STARTS_HELD = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(198)
                .template("Role '%s' starts no worker on harness '%s' until %s, the usage limit is reached: %s")
                .build();
    }

    /** ERROR level messages. */
    @UtilityClass
    public static final class ERROR {

        /**
         * Logged when the bound socket cannot be set to mode {@code 0600} or {@code state/runtime.json} cannot be
         * written; the runtime exits with code {@code 77}.
         * <p>
         * The component is {@code SocketBinding} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord SOCKET_NOT_SECURED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(200)
                .template("Socket '%s' could not be secured or recorded, exiting with code 77")
                .build();

        /**
         * Logged when a request of {@code /api/v1/credentials/{key}} fails in the backend (locked keyring, insecure
         * or invalid credential file, keyring error); never contains the secret.
         * <p>
         * The component is {@code CredentialsResource} of the assembly {@code pm-mcp-server}.
         */
        public static final LogRecord CREDENTIAL_STORE_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(201)
                .template("Credential store '%s' failed: %s")
                .build();

        /**
         * Logged when a lock is requested against the total lock order; the request is refused with the internal
         * fault {@code lock_order_violation}, nothing is acquired, and a {@code lock_order_violation} audit record is
         * written.
         * <p>
         * The component is {@code FileLockManager}.
         */
        public static final LogRecord LOCK_ORDER_VIOLATION = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(202)
                .template("Lock order violation: '%s' requested while holding %s")
                .build();

        /**
         * Logged when a step of the service manager fails during install or uninstall of the per-user service unit;
         * names the step ({@code load}, {@code disable} or {@code unload}) and the failure (the command with its exit
         * code and output, or why it could not run), never an environment value; the failure is reported to the
         * caller.
         * <p>
         * The component is {@code ServiceUnitInstaller}.
         */
        public static final LogRecord SERVICE_MANAGER_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(203)
                .template("Service manager command '%s' failed: %s")
                .build();

        /**
         * Logged when a step of the per-project recovery fails, or throws instead of reporting its failure; names the
         * project id, the step and the reason. A recovery the executor rejects is recorded under the first step, a
         * failure after the last step under the last one. The recovery of that project stops there; other projects are
         * unaffected.
         * <p>
         * The component is {@code ProjectRecovery}.
         */
        public static final LogRecord PROJECT_RECOVERY_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(204)
                .template("Recovery of project '%s' failed in step '%s': %s")
                .build();

        /**
         * Logged when a scheduled run of the periodic sweep fails outside its steps (reading the enrolled projects,
         * the recovery state of a project, the clock); names the failure. The schedule stays alive and the next run
         * takes place at the next tick once the period has passed since it started.
         * <p>
         * The component is {@code PeriodicSweep}.
         */
        public static final LogRecord PERIODIC_SWEEP_RUN_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(205)
                .template("Periodic sweep run failed, the next run takes place at the next tick once the period has "
                        + "passed: %s")
                .build();

        /**
         * Logged when the enrolment integrity key exists and cannot be read, or cannot be created: an insecure or
         * malformed key file, or a failing credential store; names the source (the key file
         * {@code state/enrolment-hmac.key}, or the credential store with the account {@code enrolment-integrity-key})
         * and the reason code, never the key. The read or the write that needed the key fails.
         * <p>
         * The component is {@code EnrolmentKey}.
         */
        public static final LogRecord ENROLMENT_KEY_UNAVAILABLE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(206)
                .template("Enrolment integrity key unavailable from '%s': %s")
                .build();

        /**
         * Logged when a step of the settlement of a job fails (the fate cannot be written, the slot cannot be
         * released); names the job id, the step and the reason, and carries the runtime fault of the step as the
         * exception of the log call where the step has one. After a failed fate no step runs, so a released slot
         * never precedes the recorded fate; a job whose fate was not written stays {@code running} in its record and
         * is settled {@code killed} by the recovery. After any other failed step the slot release, the removal of the
         * job's private directory and the change-ledger row still run ({@code JobSettlement.runsAfterFailure}), and
         * the other steps are skipped, each logged as {@code PM_RUNTIME-169}. Logged by the runner only, for the
         * settlement of its own jobs: a settlement the recovery of a project runs ({@code JobRecoveryStep}) and that
         * stops fails the recovery step, which is logged as {@code PM_RUNTIME-204}.
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord JOB_SETTLEMENT_STEP_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(207)
                .template("Settlement of job '%s' stopped at step '%s': %s")
                .build();

        /**
         * Logged by the handler of the virtual thread that waits for a job when that thread ends with an exception or
         * an error (for example of the output parser, of the termination protocol, or of the settlement itself), with
         * the failure; names the job id and the failure. A settlement from what the runner observed may have run
         * before it: after the end of the process, the job is settled without the parser's finding; before it, the
         * process is ended through its handle and the job is settled from what the runner observed then. That
         * settlement is not a guarantee: a fault of the lock manager inside the settlement can be the failure itself
         * or can precede the fallback, and a fallback that fails is followed by a last-resort ended record
         * ({@code PM_RUNTIME-209} if that fails too). The job has left the running jobs.
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord JOB_SUPERVISION_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(208)
                .template("Supervision of job '%s' failed: %s")
                .build();

        /**
         * Logged when the fallback settlement of a job whose supervision failed threw and the last-resort attempt
         * could not write its record either: the record the fallback was about to write is retried once, and when the
         * derivation itself failed, a minimal ended record ({@code indeterminate}, row 5) is written; names the job and
         * the failure. The record stays {@code running} and the recovery of the next runtime start settles it.
         * <p>
         * The component is {@code SubprocessJobRunner}.
         */
        public static final LogRecord JOB_LAST_RESORT_FAILED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(209)
                .template("Last-resort settlement of job '%s' failed: %s")
                .build();
    }
}
