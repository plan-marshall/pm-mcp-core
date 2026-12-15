/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.BuildLogText;
import de.planmarshall.core.build.UnparsedEvidence;
import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;

/**
 * The plan-scoped evidence store {@code plans/<plan_id>/evidence/} holding the append-only failure ledger
 * {@code failures.jsonl} and secret-redacted, ingestion-validated untrusted tail excerpts under {@code excerpts/}.
 *
 * @since 0.1
 */
public final class EvidenceDirectory {

    /** Name of the evidence directory under a plan directory. */
    public static final String EVIDENCE_DIRECTORY = "evidence";

    /** Name of the append-only failure envelope ledger file. */
    public static final String FAILURES_FILE = "failures.jsonl";

    /** Name of the subdirectory holding validated untrusted tail excerpts. */
    public static final String EXCERPTS_DIRECTORY = "excerpts";

    private static final Pattern SAFE_EXCERPT_NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,127}");
    private static final Set<PosixFilePermission> OWNER_READ_WRITE = EnumSet.of(
            PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
    private static final Set<PosixFilePermission> OWNER_ALL = EnumSet.of(
            PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE);

    private final Path planDir;
    private final Path evidenceDir;
    private final Path excerptsDir;
    private final JsonlStoreFile storeFile;
    private final LockManager lockManager;

    /**
     * What a lock-free read of {@code failures.jsonl} found.
     *
     * @param records        valid decoded envelopes in file order
     * @param refused        lines refused by {@link FailureEnvelopeCodec}
     * @param tornTailOffset byte offset of an unterminated trailing write, or {@code null} when clean
     * @since 0.1
     */
    public record ReadResult(
    List<FailureEnvelope> records,
    List<JsonlStoreFile.Refused<FailureEnvelope>> refused,
    @Nullable Long tornTailOffset) {

        /** Defensively freezes record and refused lists. */
        public ReadResult {
            records = List.copyOf(records);
            refused = List.copyOf(refused);
        }
    }

    /**
     * @param planDirectory the plan's directory {@code plans/<plan_id>/}
     * @param failuresLock  the leaf lock key guarding {@code plans/<plan_id>/evidence/failures.jsonl}
     * @param lockManager   the lock manager of the runtime
     */
    public EvidenceDirectory(Path planDirectory, LockKey failuresLock, LockManager lockManager) {
        Objects.requireNonNull(planDirectory, "planDirectory");
        Objects.requireNonNull(failuresLock, "failuresLock");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.planDir = planDirectory.toAbsolutePath().normalize();
        this.evidenceDir = this.planDir.resolve(EVIDENCE_DIRECTORY);
        this.excerptsDir = evidenceDir.resolve(EXCERPTS_DIRECTORY);
        var file = evidenceDir.resolve(FAILURES_FILE);
        if (failuresLock.level() != LockLevel.LEAF || !failuresLock.lockFile().equals(file)) {
            throw new IllegalArgumentException(
                    "Evidence failure ledger must be guarded by its own leaf lock: " + file);
        }
        this.storeFile = new JsonlStoreFile(file, failuresLock);
    }

    /** @return the {@code evidence/} directory, absolute and normalized */
    public Path evidenceDirectory() {
        return evidenceDir;
    }

    /** @return the {@code evidence/excerpts/} directory, absolute and normalized */
    public Path excerptsDirectory() {
        return excerptsDir;
    }

    /** @return the {@code evidence/failures.jsonl} ledger file, absolute and normalized */
    public Path failuresStore() {
        return storeFile.store();
    }

    /**
     * Reads all complete records from {@code failures.jsonl} without taking a lock.
     *
     * @return the decoded envelopes, refused lines, and any torn-tail offset
     */
    public ReadResult readFailures() {
        var content = storeFile.snapshot();
        var entries = content.decode(FailureEnvelope.FORMAT_VERSION,
                line -> FailureEnvelopeCodec.read(storeFile.store(), line));
        var records = new ArrayList<FailureEnvelope>();
        var refused = new ArrayList<JsonlStoreFile.Refused<FailureEnvelope>>();
        for (var entry : entries) {
            switch (entry) {
                case JsonlStoreFile.Accepted<FailureEnvelope> accepted -> records.add(accepted.value());
                case JsonlStoreFile.Refused<FailureEnvelope> bad -> refused.add(bad);
            }
        }
        return new ReadResult(records, refused, content.tornTailOffset());
    }

    /**
     * Acquires the ledger leaf lock, repairs any torn tail, allocates monotonic {@code FL-<n>} identities, and appends
     * all envelopes in one serialized block under the failures leaf lock ({@link JsonlStoreFile}). Not an all-or-none
     * transaction: if the underlying channel write fails mid-batch, earlier complete records and a torn trailing write
     * can remain (repaired on the next locked read).
     *
     * @param auditSink sink receiving any torn-tail repair event
     * @param envelopes failure envelopes whose {@code failureId} will be assigned sequentially by the store
     * @return the appended envelopes carrying their store-assigned {@code FL-<n>} identities
     */
    public List<FailureEnvelope> append(AuditSink auditSink, List<FailureEnvelope> envelopes) {
        Objects.requireNonNull(auditSink, "auditSink");
        Objects.requireNonNull(envelopes, "envelopes");
        if (envelopes.isEmpty()) {
            return List.of();
        }
        rejectSymlinksUnderPlanRoot(storeFile.store());
        ensureDirectory(evidenceDir);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            return append(transaction, auditSink, envelopes);
        }
    }

    /**
     * Appends envelopes in one serialized block under an already-held {@link LockTransaction} owning
     * {@link #failuresStore()}'s leaf lock. Not an all-or-none transaction: if the underlying channel write fails
     * mid-batch, earlier complete records and a torn trailing write can remain (repaired on the next locked read).
     *
     * @param transaction open transaction holding the failures leaf lock
     * @param auditSink   sink receiving any torn-tail repair event
     * @param envelopes   failure envelopes whose {@code failureId} will be assigned sequentially by the store
     * @return the appended envelopes carrying their store-assigned {@code FL-<n>} identities
     */
    public List<FailureEnvelope> append(LockTransaction transaction, AuditSink auditSink,
            List<FailureEnvelope> envelopes) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(auditSink, "auditSink");
        Objects.requireNonNull(envelopes, "envelopes");
        if (envelopes.isEmpty()) {
            return List.of();
        }
        rejectSymlinksUnderPlanRoot(storeFile.store());
        ensureDirectory(evidenceDir);
        storeFile.read(transaction);
        long sequence = EpicLedgerIds.nextFailureSequence(storeFile);
        var assigned = new ArrayList<FailureEnvelope>(envelopes.size());
        var block = new ByteArrayOutputStream();
        for (var envelope : envelopes) {
            if (sequence == Long.MAX_VALUE && assigned.size() + 1 < envelopes.size()) {
                throw new IllegalStateException("Failure id sequence exhausted");
            }
            var allocated = envelope.toBuilder()
                    .failureId(EpicLedgerIds.FAILURE_PREFIX + sequence)
                    .build();
            sequence++;
            assigned.add(allocated);
            var line = FailureEnvelopeCodec.write(allocated);
            block.writeBytes(line);
            block.write('\n');
        }
        storeFile.append(transaction, block.toByteArray(), auditSink);
        return List.copyOf(assigned);
    }

    /**
     * Sanitizes (ANSI-strips, secret-redacts, UTF-8 byte-bounds), validates via {@code refusedByIngestion}, and
     * atomically persists an untrusted tail excerpt under {@code evidence/excerpts/<name>}.
     *
     * @param name              safe single-segment file name
     * @param rawExcerpt        raw excerpt text from an untrusted build or command log
     * @param refusedByIngestion gate returning {@code true} if the sanitized text still fails ingestion checks
     * @return path to the persisted excerpt file under {@link #excerptsDirectory()}
     * @throws IllegalArgumentException if {@code name} is invalid or {@code refusedByIngestion} refuses the excerpt
     */
    public Path writeExcerpt(String name, String rawExcerpt, Predicate<String> refusedByIngestion) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(rawExcerpt, "rawExcerpt");
        Objects.requireNonNull(refusedByIngestion, "refusedByIngestion");
        if (!SAFE_EXCERPT_NAME.matcher(name).matches() || name.contains("..")) {
            throw new IllegalArgumentException("Invalid excerpt file name: " + name);
        }
        var target = excerptsDir.resolve(name).toAbsolutePath().normalize();
        if (!target.getParent().equals(excerptsDir)) {
            throw new IllegalArgumentException("Excerpt path escapes excerpts directory: " + name);
        }
        String clean = sanitizeExcerpt(rawExcerpt);
        if (refusedByIngestion.test(clean)) {
            throw new IllegalArgumentException("Excerpt refused by ingestion validator: " + name);
        }
        rejectSymlinksUnderPlanRoot(excerptsDir);
        ensureDirectory(excerptsDir);
        rejectSymlinksUnderPlanRoot(target);
        writeAtomicOwnerOnly(target, clean.getBytes(StandardCharsets.UTF_8));
        return target;
    }

    private void rejectSymlinksUnderPlanRoot(Path candidate) {
        Path cursor = planDir;
        if (Files.isSymbolicLink(cursor)) {
            throw new IllegalArgumentException("Refusing to write evidence through a symbolic link: " + cursor);
        }
        for (Path segment : planDir.relativize(candidate)) {
            cursor = cursor.resolve(segment);
            if (Files.isSymbolicLink(cursor)) {
                throw new IllegalArgumentException("Refusing to write evidence through a symbolic link: " + cursor);
            }
        }
    }

    private static String sanitizeExcerpt(String rawExcerpt) {
        String stripped = BuildLogText.stripAnsi(rawExcerpt).replace('\r', '\n');
        String redacted = SecretRedactor.redactText(stripped).orElseThrow();
        return truncateUtf8Bytes(redacted, UnparsedEvidence.MAX_BYTES);
    }

    private static String truncateUtf8Bytes(String text, int maxBytes) {
        int bytes = 0;
        int index = 0;
        while (index < text.length()) {
            int cp = text.codePointAt(index);
            int cpBytes = utf8ByteLength(cp);
            if (bytes + cpBytes > maxBytes) {
                return text.substring(0, index);
            }
            bytes += cpBytes;
            index += Character.charCount(cp);
        }
        return text;
    }

    private static int utf8ByteLength(int codePoint) {
        if (codePoint <= 0x7F) {
            return 1;
        }
        if (codePoint <= 0x7FF) {
            return 2;
        }
        return codePoint <= 0xFFFF ? 3 : 4;
    }

    private static void ensureDirectory(Path dir) {
        try {
            FileAttribute<?>[] attributes = dir.getFileSystem().supportedFileAttributeViews().contains("posix")
                    ? new FileAttribute<?>[]{PosixFilePermissions.asFileAttribute(OWNER_ALL)}
                    : new FileAttribute<?>[0];
            Files.createDirectories(dir, attributes);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot create evidence directory: " + dir, e);
        }
    }

    private static void writeAtomicOwnerOnly(Path target, byte[] bytes) {
        var temp = target.resolveSibling(target.getFileName() + ".tmp." + UUID.randomUUID());
        Set<StandardOpenOption> options = EnumSet.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        FileAttribute<?>[] attributes = temp.getFileSystem().supportedFileAttributeViews().contains("posix")
                ? new FileAttribute<?>[]{PosixFilePermissions.asFileAttribute(OWNER_READ_WRITE)}
                : new FileAttribute<?>[0];
        try {
            try (var channel = FileChannel.open(temp, options, attributes)) {
                var buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                channel.force(true);
            }
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException suppressed) {
                e.addSuppressed(suppressed);
            }
            throw new UncheckedIOException("Cannot write excerpt file: " + target, e);
        }
    }
}
