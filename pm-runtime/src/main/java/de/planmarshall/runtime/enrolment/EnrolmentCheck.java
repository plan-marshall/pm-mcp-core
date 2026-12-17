/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.enrolment;

import de.cuioss.tools.logging.CuiLogger;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.EnrolmentStore;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.runtime.credentials.SecretStoreException;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The enrolment check (PM-EXEC-2, PM-SEC-4, PM-SEC-5): what the runtime runs before it trusts anything in a project's
 * enrolment file. Two callers run it: the project's recovery as its first step
 * ({@link de.planmarshall.runtime.start.EnrolmentIntegrityStep},
 * {@link de.planmarshall.runtime.start.RecoveryStep.Name#ENROLMENT_INTEGRITY}) before the project is first served, and
 * the verify-not-resolve check of the project's jobs as its first stage
 * ({@link de.planmarshall.runtime.job.VerifyNotResolvePipeline}). The operator writes of {@link Enrolments} do not run
 * it: they write or re-baseline the pair the check verifies, and refuse through the same paths ({@code enrolment_tampered},
 * {@code enrolment_insecure}, {@code enrolment_invalid}) so a refusal reads and is recorded the same wherever it arises. The runtime has no
 * {@code enter} request, so nothing runs the check there.
 * <p>
 * The check runs under the project's enrolment lock, in this order, and the first failure refuses:
 * <ol>
 * <li>the per-use checks of the file and its sidecar ({@code enrolment_insecure}), each bound to the one no-follow
 * read of the file ({@code EnrolmentFileCheck.snapshot}) whose bytes the later steps use;</li>
 * <li>a sidecar without its file, a file without its sidecar ({@code enrolment_tampered});</li>
 * <li>the strict read of the sidecar record;</li>
 * <li>the size and SHA-256 of the file against the record ({@code enrolment_tampered});</li>
 * <li>the HMAC of the file under the integrity key against the record ({@code enrolment_tampered}; also when the key
 * does not exist in the active key source, with a reason that names a switch of the key source between the keyring
 * and the key file as the usual cause);</li>
 * <li>the strict read of the file.</li>
 * </ol>
 * <p>
 * A refusal as {@code enrolment_tampered} names the operator command that re-baselines the file. A refusal as
 * {@code enrolment_tampered} or {@code enrolment_insecure} is logged and handed to the audit sink, and so is a refusal
 * of a strict read ({@code unreadable}, {@code format_outdated}, {@code format_newer}), which is recorded as
 * {@code enrolment_invalid} and keeps its own outcome; a sink that fails does not lift the refusal. Every refusal
 * blocks only the refused project.
 *
 * @since 0.1
 */
public final class EnrolmentCheck {

    /** The reason of a sidecar without its enrolment file. */
    static final String SIDECAR_WITHOUT_FILE = "sidecar without its enrolment file";

    /** The reason of an enrolment file without its sidecar. */
    static final String FILE_WITHOUT_SIDECAR = "enrolment file without its sidecar";

    /** The reason of a file whose size or SHA-256 is not the recorded one. */
    static final String DIGEST_MISMATCH = "size or SHA-256 differs from the sidecar record";

    /** The reason of a file whose HMAC is not the recorded one. */
    static final String HMAC_MISMATCH = "HMAC differs from the sidecar record";

    /**
     * The reason of a file that cannot be verified, and of an enrolment write that is refused, because the integrity
     * key does not exist in the active key source while enrolment files exist.
     */
    static final String KEY_ABSENT = "the integrity key does not exist in the active key source (keyring or key file);"
            + " a switch of the key source strands the enrolments written under the other one";

    private static final CuiLogger LOGGER = new CuiLogger(EnrolmentCheck.class);

    /** The refusals of a strict read, which the check records as {@code enrolment_invalid}. */
    private static final Set<StoreRefusal.Outcome> STRICT_READ_REFUSALS = EnumSet.of(StoreRefusal.Outcome.UNREADABLE,
            StoreRefusal.Outcome.FORMAT_OUTDATED, StoreRefusal.Outcome.FORMAT_NEWER);

    private final EnrolmentStore store;
    private final EnrolmentKey key;
    private final EnrolmentFileCheck fileCheck;
    private final AuditSink auditSink;
    private final Consumer<WorkflowStatus.Integrity> tamperRaise;

    /**
     * @param store       the enrolment store
     * @param key         the enrolment integrity key
     * @param fileCheck   the per-use checks
     * @param auditSink   where a refusal is recorded
     * @param tamperRaise hands the {@code enrolment_tampered} cause of every tampered refusal that carries recorded
     *                    digest evidence — a size or SHA-256 mismatch, an HMAC mismatch, a missing integrity key, and
     *                    a sidecar whose enrolment file is missing (its recorded digest is read from the sidecar) — to
     *                    its raiser, which raises the condition {@code integrity_breach} on every plan of the project.
     *                    A file without its sidecar has no recorded digest to name in a cause and raises none; the
     *                    refusal still blocks the project. The wiring to the raiser is the assembly's, and the
     *                    constructor asks for it so a caller cannot silently skip the raise. The raiser may fail with
     *                    any runtime exception or error; such a fault is suppressed onto the refusal and never replaces
     *                    it or loses its audit record
     */
    public EnrolmentCheck(EnrolmentStore store, EnrolmentKey key, EnrolmentFileCheck fileCheck, AuditSink auditSink,
            Consumer<WorkflowStatus.Integrity> tamperRaise) {
        this.store = Objects.requireNonNull(store, "store");
        this.key = Objects.requireNonNull(key, "key");
        this.fileCheck = Objects.requireNonNull(fileCheck, "fileCheck");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.tamperRaise = Objects.requireNonNull(tamperRaise, "tamperRaise");
    }

    /**
     * Checks the project's enrolment and reads it. The project's enrolment lock is acquired in the transaction if it
     * does not hold it yet. A refusal of the strict read of the sidecar or the file ({@code unreadable},
     * {@code format_outdated}, {@code format_newer}) is logged ({@code PM_RUNTIME-120}) and audited as
     * {@code enrolment_invalid} with the reason {@code <outcome code> in <file name>}, and thrown as it is.
     *
     * @param transaction the transaction of the caller
     * @param projectId   the project
     * @return the verified enrolment
     * @throws StoreRefusal           as {@code enrolment_insecure} or {@code enrolment_tampered}; as {@code absent} if
     *                                neither the file nor its sidecar exists; as {@code unreadable},
     *                                {@code format_outdated} or {@code format_newer} for the sidecar or the file
     * @throws SecretStoreException   if the integrity key exists and cannot be read
     * @throws InternalFaultException if the lock must not be acquired after the locks the transaction holds
     * @throws UncheckedIOException   if a file cannot be read
     */
    public ProjectEnrolment verify(LockTransaction transaction, String projectId) {
        Objects.requireNonNull(transaction, "transaction");
        transaction.acquire(store.lockKey(projectId));
        var file = store.file(projectId);
        var sidecarFile = store.sidecar(projectId);
        var content = readChecked(file, projectId);
        var sidecarContent = readChecked(sidecarFile, projectId);
        if (content.isEmpty() && sidecarContent.isEmpty()) {
            throw StoreRefusal.absent(file, ProjectEnrolment.FORMAT_VERSION);
        }
        if (content.isEmpty()) {
            var refusal = tampered(sidecarFile, projectId, SIDECAR_WITHOUT_FILE);
            var sidecar = strictRead(sidecarFile, projectId, () -> store.decodeSidecar(projectId, sidecarContent.get()));
            throw refusedWithRaise(refusal, missingFileCause(file, sidecar.digest()));
        }
        if (sidecarContent.isEmpty()) {
            throw tampered(file, projectId, FILE_WITHOUT_SIDECAR);
        }
        var bytes = content.get();
        var sidecar = strictRead(sidecarFile, projectId, () -> store.decodeSidecar(projectId, sidecarContent.get()));
        if (!sidecar.matches(bytes)) {
            throw refusedWithRaise(tampered(file, projectId, DIGEST_MISMATCH),
                    enrolmentCause(file, sidecar.digest(), StoreDigest.of(bytes)));
        }
        var integrityKey = key.read();
        if (integrityKey.isEmpty()) {
            throw refusedWithRaise(tampered(file, projectId, KEY_ABSENT),
                    enrolmentCause(file, sidecar.digest(), StoreDigest.of(bytes)));
        }
        if (!EnrolmentHmac.verify(integrityKey.get(), bytes, sidecar.hmac())) {
            throw refusedWithRaise(tampered(file, projectId, HMAC_MISMATCH),
                    enrolmentCause(file, sidecar.digest(), StoreDigest.of(bytes)));
        }
        return strictRead(file, projectId, () -> store.decode(projectId, bytes));
    }

    /**
     * Runs a strict read; a refusal as {@code unreadable}, {@code format_outdated} or {@code format_newer} is logged
     * and audited as {@code enrolment_invalid} and rethrown as it is, any other refusal passes through.
     */
    private <T> T strictRead(Path file, String projectId, Supplier<T> read) {
        try {
            return read.get();
        } catch (StoreRefusal e) {
            if (STRICT_READ_REFUSALS.contains(e.outcome())) {
                var reason = e.outcome().code() + " in " + file.getFileName();
                LOGGER.warn(WARN.ENROLMENT_INVALID, projectId, reason);
                recorded(auditSink, e, AuditEvent.enrolmentInvalid(projectId, reason));
            }
            throw e;
        }
    }

    /**
     * Takes the no-follow snapshot of the file and answers its bytes; empty if it does not exist.
     */
    private Optional<byte[]> readChecked(Path file, String projectId) {
        var snapshot = fileCheck.snapshot(file);
        var violation = snapshot.violation();
        if (violation.isPresent()) {
            throw insecure(auditSink, file, projectId, violation.get());
        }
        return snapshot.content();
    }

    private StoreRefusal tampered(Path file, String projectId, String reason) {
        return tampered(auditSink, file, projectId, reason);
    }

    /**
     * Hands the cause to the raiser once the refusal — logged and audited by {@link #tampered} — is secure: a raiser
     * that throws is added to the refusal as suppressed, so the {@code enrolment_tampered} refusal still stands and
     * its audit event is not lost.
     */
    // java:S1181 does not apply: the raiser is the assembly's seam; a failing raise must not replace the refusal
    // or lose its audit record (ADR 035 class (c), PLAN-CL-17 D5).
    @SuppressWarnings("java:S1181") // last-resort handler recorded in ADR 035 class (c); refusal audit is context only
    private StoreRefusal refusedWithRaise(StoreRefusal refusal, WorkflowStatus.Integrity cause) {
        try {
            tamperRaise.accept(cause);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException | Error e) {
            refusal.addSuppressed(e);
        }
        return refusal;
    }

    /** @return the {@code enrolment_tampered} cause of the refused file, with the recorded and current size and digest */
    private static WorkflowStatus.Integrity enrolmentCause(Path file, StoreDigest recorded, StoreDigest current) {
        return WorkflowStatus.Integrity.builder()
                .kind("enrolment_tampered")
                .store(file.getFileName().toString())
                .recordedSize(recorded.size())
                .currentSize(current.size())
                .recordedDigest(recorded.sha256())
                .currentDigest(current.sha256())
                .parts(List.of())
                .build();
    }

    /** @return the {@code enrolment_tampered} cause of a missing enrolment file, whose recorded digest is the sidecar's */
    private static WorkflowStatus.Integrity missingFileCause(Path file, StoreDigest recorded) {
        return WorkflowStatus.Integrity.builder()
                .kind("enrolment_tampered")
                .store(file.getFileName().toString())
                .recordedSize(recorded.size())
                .currentSize(null)
                .recordedDigest(recorded.sha256())
                .currentDigest(null)
                .parts(List.of())
                .build();
    }

    /**
     * Builds the refusal as {@code enrolment_tampered}, which names the operator command that re-baselines the file,
     * logs it and hands it to the audit sink; a sink that fails does not lift the refusal. The enrolment write refuses
     * through this path too, so a refusal reads and is recorded the same wherever it arises.
     *
     * @param auditSink where the refusal is recorded
     * @param file      the refused enrolment file or sidecar
     * @param projectId the project
     * @param reason    why the file is refused
     * @return the refusal, for the caller to throw
     */
    static StoreRefusal tampered(AuditSink auditSink, Path file, String projectId, String reason) {
        LOGGER.warn(WARN.ENROLMENT_TAMPERED, projectId, reason);
        return recorded(auditSink, StoreRefusal.enrolmentTampered(file, projectId, reason),
                AuditEvent.enrolmentTampered(projectId, reason));
    }

    /**
     * Builds the refusal as {@code enrolment_insecure}, logs it and hands it to the audit sink; a sink that fails does
     * not lift the refusal. The re-baseline refuses through this path too, so a refusal reads and is recorded the same
     * wherever it arises.
     *
     * @param auditSink where the refusal is recorded
     * @param file      the refused enrolment file or sidecar
     * @param projectId the project
     * @param reason    why the file is refused
     * @return the refusal, for the caller to throw
     */
    static StoreRefusal insecure(AuditSink auditSink, Path file, String projectId, String reason) {
        LOGGER.warn(WARN.ENROLMENT_INSECURE, projectId, reason);
        return recorded(auditSink, StoreRefusal.enrolmentInsecure(file, reason),
                AuditEvent.enrolmentInsecure(projectId, reason));
    }

    /**
     * Builds the refusal as {@code enrolment_invalid}, logs it and hands it to the audit sink; a sink that fails does
     * not lift the refusal. The enrolment write and the re-baseline refuse an enrolment that violates the enrolment
     * policy through this path, so a refusal reads and is recorded the same wherever it arises.
     *
     * @param auditSink where the refusal is recorded
     * @param file      the refused enrolment file
     * @param projectId the project
     * @param reason    which rule is violated, and by which value
     * @return the refusal, for the caller to throw
     */
    static StoreRefusal invalid(AuditSink auditSink, Path file, String projectId, String reason) {
        LOGGER.warn(WARN.ENROLMENT_INVALID, projectId, reason);
        return recorded(auditSink, StoreRefusal.enrolmentInvalid(file, projectId, reason),
                AuditEvent.enrolmentInvalid(projectId, reason));
    }

    /**
     * Hands the event of a refusal to the audit sink, directly and not owed: a refusal changed nothing. A sink that
     * fails does not lift the refusal; its failure is added to the refusal as a suppressed exception.
     *
     * @param <T>       the type of the refusal
     * @param auditSink where the refusal is recorded
     * @param refusal   the refusal
     * @param event     the audit event of the refusal
     * @return the refusal, for the caller to throw
     */
    static <T extends Throwable> T recorded(AuditSink auditSink, T refusal, AuditEvent event) {
        try {
            auditSink.append(event);
        } catch (UncheckedIOException e) {
            refusal.addSuppressed(e);
        }
        return refusal;
    }
}
