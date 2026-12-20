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

import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.HashMap;
import lombok.Builder;

import de.planmarshall.api.MachinePaths;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.speech.SpeechTranscription;

/**
 * Steps 1 to 5 of the runtime's startup sequence, run before the HTTP server binds the socket
 * (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Startup Sequence).
 * <ol>
 * <li>Acquire the singleton lock; a runtime that loses writes nothing.</li>
 * <li>Remove a stale {@code run/runtime.sock} and {@code state/runtime.json}, only while holding the lock.</li>
 * <li>Check the socket path length, create and verify the directories ({@link BaseDirectoryCheck}).</li>
 * <li>Bounded verification: work whose cost does not grow with the number of projects, plans or jobs. The audit
 * chain is verified through {@link AuditChainVerification}; a broken chain is logged with its reason, its first broken
 * line and its diagnostic, which names the file the line is counted in (the current log, the audit index or a rotated
 * file), handed to the audit sink as an {@value #AUDIT_CHAIN_BROKEN} record carrying {@value #DETAIL_REASON},
 * {@value #DETAIL_FIRST_BROKEN_LINE} (for {@code link_broken} only) and {@value #DETAIL_OS_PRINCIPAL}, and carried in
 * {@link Outcome.Ready}; it is never repaired, and the start goes on. The record names no file: the specification
 * gives the {@value #AUDIT_CHAIN_BROKEN} record no detail for it. No store or unit work is done: no enrolment, plan
 * or job file is read.</li>
 * <li>Write a fresh runtime token.</li>
 * </ol>
 * Steps 2 to 5 run only while the singleton lock is held. Steps 6 (bind, runtime record) and 7 (ready) run inside
 * Quarkus ({@link SocketBinding}).
 *
 * @param paths      the machine paths
 * @param user       the name of the running user, the expected owner of the base and the OS principal of the
 *                   {@value #AUDIT_CHAIN_BROKEN} record
 * @param auditChain the audit chain verification of step 4; {@link AuditChainVerification#NONE} while no chain exists
 * @param auditSink  where step 4 hands over the record of a broken audit chain
 * @since 0.1
 */
@Builder
public record StartupSequence(MachinePaths paths, String user, AuditChainVerification auditChain,
AuditSink auditSink) {

    private static final CuiLogger LOGGER = new CuiLogger(StartupSequence.class);

    /** The name of the event that records a broken audit chain found by the bounded verification. */
    public static final String AUDIT_CHAIN_BROKEN = "audit_chain_broken";

    /** The category of the {@value #AUDIT_CHAIN_BROKEN} record. */
    public static final String CATEGORY_SECURITY = "security";

    /** The outcome of the {@value #AUDIT_CHAIN_BROKEN} record: the verification failed. */
    public static final String OUTCOME_FAILED = "failed";

    /**
     * The detail of the {@value #AUDIT_CHAIN_BROKEN} record that names why the chain is broken, by the wire name of
     * its {@link AuditChainVerification.BreakReason}.
     */
    public static final String DETAIL_REASON = "reason";

    /**
     * The detail of the {@value #AUDIT_CHAIN_BROKEN} record that holds the first broken line of the log; present only
     * for the reason {@code link_broken}.
     */
    public static final String DETAIL_FIRST_BROKEN_LINE = "first_broken_line";

    /**
     * The detail of the {@value #AUDIT_CHAIN_BROKEN} record that names the OS principal the runtime runs as; the
     * record is machine-level and carries no other identity.
     */
    public static final String DETAIL_OS_PRINCIPAL = "os_principal";

    /** The first broken line the log message and the status text show for a reason without a line. */
    static final String NO_LINE = "none";

    /**
     * The result of the steps before the bind.
     */
    public sealed interface Outcome {

        /**
         * The runtime holds the lock, the base is verified and the token written.
         *
         * @param lock         the held singleton lock
         * @param verification the outcome of the audit chain verification of step 4, for the status to show
         */
        record Ready(RuntimeLock lock, AuditChainVerification.Outcome verification) implements Outcome {
        }

        /** Another runtime holds the singleton lock; nothing was written. */
        record LockHeld() implements Outcome {
        }

        /**
         * A permission violation or an over-long socket path refuses the start (exit code 77).
         *
         * @param diagnostic the diagnostic naming the path
         */
        record Refused(String diagnostic) implements Outcome {
        }
    }

    /** Exit code of a refused start ({@code EX_NOPERM}). */
    public static final int EXIT_REFUSED = 77;

    /**
     * Runs steps 1 to 5.
     *
     * @param random the source of the runtime token
     * @return the outcome; on {@link Outcome.Ready} the caller keeps the lock for the process lifetime
     * @throws IOException if a file operation fails
     */
    public Outcome run(SecureRandom random) throws IOException {
        var acquired = RuntimeLock.tryAcquire(paths.runtimeLock());
        if (acquired.isEmpty()) {
            return new Outcome.LockHeld();
        }
        var lock = acquired.get();
        try {
            Files.deleteIfExists(paths.socket());
            Files.deleteIfExists(paths.runtimeRecord());
            var violation = new BaseDirectoryCheck(paths, user).run();
            if (violation.isPresent()) {
                lock.close();
                return new Outcome.Refused(violation.get());
            }
            SpeechTranscription.sweepLogs(paths.base());
            var verification = boundedVerification();
            new RuntimeTokenFile(paths.runtimeToken()).writeFresh(random);
            return new Outcome.Ready(lock, verification);
            // The lock is released on every failed startup step, whatever its failure class.
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (IOException | RuntimeException e) {
            lock.closeAfterFailure(e);
            throw e;
        } catch (Error e) {
            lock.closeAfterFailure(e);
            throw e;
        }
    }

    /**
     * Step 4: verifies the audit chain, records a broken chain and goes on whatever the outcome.
     */
    private AuditChainVerification.Outcome boundedVerification() {
        var verification = auditChain.verify();
        if (verification instanceof AuditChainVerification.Outcome.Broken broken) {
            LOGGER.warn(WARN.AUDIT_CHAIN_BROKEN, broken.reason().wireName(), line(broken), broken.diagnostic());
            recordBrokenChain(broken);
        }
        LOGGER.info(INFO.BOUNDED_VERIFICATION_FINISHED, describe(verification));
        return verification;
    }

    /**
     * Hands the {@value #AUDIT_CHAIN_BROKEN} record to the audit sink: the reason, the first broken line for
     * {@code link_broken}, and the OS principal; never the diagnostic, which may name more than the specification lets
     * a record carry.
     */
    private void recordBrokenChain(AuditChainVerification.Outcome.Broken broken) {
        var details = new HashMap<String, Object>();
        details.put(DETAIL_REASON, broken.reason().wireName());
        var firstBrokenLine = broken.firstBrokenLine();
        if (firstBrokenLine != null) {
            details.put(DETAIL_FIRST_BROKEN_LINE, firstBrokenLine);
        }
        details.put(DETAIL_OS_PRINCIPAL, user);
        var event = AuditEvent.builder().event(AUDIT_CHAIN_BROKEN).category(CATEGORY_SECURITY)
                .outcome(OUTCOME_FAILED).details(details).build();
        try {
            auditSink.append(event);
        } catch (UncheckedIOException e) {
            LOGGER.warn(e, WARN.AUDIT_CHAIN_BROKEN_NOT_RECORDED, e.getMessage());
        }
    }

    private static String line(AuditChainVerification.Outcome.Broken broken) {
        var firstBrokenLine = broken.firstBrokenLine();
        return firstBrokenLine != null ? Long.toString(firstBrokenLine) : NO_LINE;
    }

    private static String describe(AuditChainVerification.Outcome verification) {
        return switch (verification) {
            case AuditChainVerification.Outcome.Intact() -> "intact";
            case AuditChainVerification.Outcome.Broken broken -> "broken (reason '" + broken.reason().wireName()
                    + "', first broken line " + line(broken) + "): " + broken.diagnostic();
            case AuditChainVerification.Outcome.NotVerified(var reason) -> "not verified (" + reason + ")";
        };
    }
}
