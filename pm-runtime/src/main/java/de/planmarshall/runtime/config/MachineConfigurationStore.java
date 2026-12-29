/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.config;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import javax.crypto.SecretKey;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.catalogue.CatalogueAudit;
import de.planmarshall.core.catalogue.CatalogueFinding;
import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.core.config.TranscribeMethods;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.AtomicStoreFile;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.LockLevel;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreSnapshot;

/**
 * The writer and reader of the machine's settings of {@code machine-config.json} that this package owns (Store Schemas §
 * Machine Configuration Store): the provider defaults ({@code providers}), how a start takes its documents
 * ({@code sources.documents_mode}), the durations of the one cleanup ({@code cleanup}), the machine's default of each
 * plan behaviour axis ({@code plan_defaults}), its speech transcription ({@code transcribe}) and its ecosystems
 * ({@code ecosystems}). The provider step of the machine's onboarding and its later runs write the
 * defaults, the machine's settings write the others, all under {@code locks/machine-config.lock}.
 * <p>
 * A write is one short transaction on the lock: it reads the document again, checks the caller's revision, replaces that
 * one member — every other member of the operator's document survives, among them {@code credentials.store}, which only
 * the credential-store aspect and the store move write — writes the document's next {@code revision} and writes it back. A
 * change against an older revision is refused with a {@link SettingsConflict} carrying the revision and the current value
 * of that member, so nothing is merged and nothing is overwritten unseen. A document that does not exist yet is created
 * with its required members at their schema defaults.
 * <p>
 * <b>The provider catalogue.</b> The document's {@code providers} are read against the machine's level file of the
 * provider catalogue, which has a lock of its own, {@code locks/catalogues.lock}. Every read and every write here takes
 * that lock first and settles a stopped write of the level file, so the file is never read beside the sidecar of
 * another write and reported as tampered. A write takes the lock of the machine configuration after it, in the order
 * of the machine store locks (Store Schemas § Lock-Free Snapshot Reads, Transaction Locks &amp; Leases), and never the
 * other way round. So a caller does not read or write here while it holds the lock of the machine configuration or
 * another lock behind that of the catalogues.
 *
 * @since 0.1
 */
public final class MachineConfigurationStore {

    /** The name of the machine configuration file below the base. */
    public static final String FILE_NAME = "machine-config.json";

    /** The revision a document that does not exist reads as. */
    private static final long NO_DOCUMENT = 0L;

    private final AtomicStoreFile storeFile;
    private final Path root;
    private final LockManager lockManager;
    private final @Nullable SecretKey integrityKey;
    private final CatalogueAudit audit;

    /**
     * What a read of the document found.
     *
     * @param providers     the machine's provider defaults; none where the document records none
     * @param documentsMode the machine's {@code sources.documents_mode}; {@link DocumentsMode#DEFAULT} where the
     *                      document records none, which is the value the schema applies
     * @param cleanup       the machine's {@code cleanup} durations; {@link CleanupDurations#defaults()} where the
     *                      document records none, which is the value the schema applies
     * @param planDefaults  the machine's {@code plan_defaults}; {@link PlanDefaults#shipped()} where the document records
     *                      none, which is the value the schema applies
     * @param transcribe    the machine's {@code transcribe}; {@link TranscribeConfiguration#off()} where the document
     *                      records none
     * @param findings      the findings of the read: a provider key that names no effective record is reported
     *                      {@code unknown_catalogue_record} and skipped
     * @param revision      the {@code revision} of the document; {@value #NO_DOCUMENT} when it does not exist
     * @since 0.1
     */
    @Builder
    public record Snapshot(ProviderDefaults providers, DocumentsMode documentsMode, CleanupDurations cleanup,
    PlanDefaults planDefaults, TranscribeConfiguration transcribe, List<CatalogueFinding> findings, long revision) {

        /** @throws NullPointerException if the findings are {@code null} */
        public Snapshot {
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
        }

        /**
         * Reports each finding to the operator in one line: its code, file, JSON pointer and reason.
         *
         * @return one message per finding, in the read's order
         */
        public List<String> findingMessages() {
            return findings.stream()
                    .map(finding -> oneLine("%s: %s%s: %s".formatted(finding.code().wireName(),
                            finding.file(), finding.pointer() == null ? "" : "#" + finding.pointer(),
                            finding.reason())))
                    .toList();
        }

        private static String oneLine(String message) {
            return message.replace("\r", "\\r").replace("\n", "\\n");
        }
    }

    /**
     * @param storeFile   the {@code machine-config.json} file with the key of the machine configuration lock
     * @param lockManager the lock manager of the runtime
     * @throws IllegalArgumentException if the key of the store file is not the machine configuration lock, its lock file
     *                                  lies too near the root to have a base above its lock directory, or the store
     *                                  file is not {@value #FILE_NAME} below the base of that lock
     */
    public MachineConfigurationStore(AtomicStoreFile storeFile, LockManager lockManager) {
        this(storeFile, lockManager, null, CatalogueAudit.NONE);
    }

    /**
     * @param storeFile    the {@code machine-config.json} file with the key of the machine configuration lock
     * @param lockManager  the lock manager of the runtime
     * @param integrityKey the enrolment integrity key for the provider catalogue, or {@code null}
     * @param audit        the sink of a tampered provider catalogue
     * @throws IllegalArgumentException if the key of the store file is not the machine configuration lock, its lock file
     *                                  lies too near the root to have a base above its lock directory, or the store
     *                                  file is not {@value #FILE_NAME} below the base of that lock
     */
    public MachineConfigurationStore(AtomicStoreFile storeFile, LockManager lockManager,
            @Nullable SecretKey integrityKey, CatalogueAudit audit) {
        this.storeFile = Objects.requireNonNull(storeFile, "storeFile");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.integrityKey = integrityKey;
        this.audit = Objects.requireNonNull(audit, "audit");
        var key = storeFile.lockKey();
        if (key.level() != LockLevel.MACHINE_STORE || !"machine-config".equals(key.id())) {
            throw new IllegalArgumentException("The machine configuration is guarded by its own lock: "
                    + key.lockFile());
        }
        var locks = key.lockFile().getParent();
        var base = locks == null ? null : locks.getParent();
        if (base == null) {
            throw new IllegalArgumentException("The lock of the machine configuration has no base above its lock "
                    + "directory: " + key.lockFile());
        }
        if (!storeFile.store().equals(base.resolve(FILE_NAME))) {
            throw new IllegalArgumentException("The machine configuration is " + FILE_NAME + " below "
                    + base + ": " + storeFile.store());
        }
        this.root = base;
    }

    /**
     * @param base the base directory of the runtime
     * @return the store file with the key of the machine configuration lock
     */
    public static AtomicStoreFile file(Path base) {
        var root = Objects.requireNonNull(base, "base").toAbsolutePath().normalize();
        return new AtomicStoreFile(root.resolve(FILE_NAME), LockKey.machineConfiguration(root));
    }

    /**
     * Reads the members this store owns and the document's revision. The document is read without its lock; the
     * provider catalogue is read under the lock of the catalogues.
     *
     * @return the defaults and settings at their recorded value, or at the schema default where the document records
     *         none; the revision is {@value #NO_DOCUMENT} if the document does not exist
     * @throws StoreRefusal         if the document is unreadable or in another format version
     * @throws UncheckedIOException if the document exists and cannot be read,
     *                              or a stopped write of the provider catalogue cannot be settled
     */
    public Snapshot read() {
        return StoreSnapshot.read(storeFile.store()).content()
                .map(document -> withCatalogue(() -> MachineConfigurationCodec.read(storeFile.store(), document,
                        integrityKey, audit)))
                .map(read -> new Snapshot(read.providers(),
                        read.documentsMode() == null ? DocumentsMode.DEFAULT : read.documentsMode(),
                        read.cleanup() == null ? CleanupDurations.defaults() : read.cleanup(),
                        read.planDefaults() == null ? PlanDefaults.shipped() : read.planDefaults(),
                        read.transcribe() == null ? TranscribeConfiguration.off() : read.transcribe(),
                        read.findings(), read.revision()))
                .orElseGet(() -> new Snapshot(ProviderDefaults.none(), DocumentsMode.DEFAULT,
                        CleanupDurations.defaults(), PlanDefaults.shipped(), TranscribeConfiguration.off(),
                        List.of(), NO_DOCUMENT));
    }

    /**
     * Refuses a change against an older revision before the caller does the work the change would discard, and answers
     * the snapshot whose revision it checked, so the caller works on the values the revision names.
     *
     * @param revision the revision the caller read
     * @return the snapshot whose revision is {@code revision}
     * @throws SettingsConflict     if the document holds another revision than {@code revision}
     * @throws StoreRefusal         if the document is unreadable or in another format version
     * @throws UncheckedIOException if the document cannot be read,
     *                              or a stopped write of the provider catalogue cannot be settled
     */
    public Snapshot requireRevision(long revision) {
        var current = read();
        if (current.revision() != revision) {
            throw new SettingsConflict(storeFile.store(), revision, current.revision(), current.providers());
        }
        return current;
    }

    /**
     * Replaces the machine's provider defaults and increments the revision.
     *
     * @param providers the defaults the provider step recorded
     * @param revision  the revision the caller read
     * @throws SettingsConflict       if the document holds another revision than {@code revision}
     * @throws StoreRefusal           if the document is unreadable or in another format version
     * @throws UncheckedIOException   if the document cannot be read or written,
     *                                or a stopped write of the provider catalogue cannot be settled
     * @throws InternalFaultException if the lock of the document must not be acquired by the transaction
     */
    public void writeProviders(ProviderDefaults providers, long revision) {
        Objects.requireNonNull(providers, "providers");
        transact(revision, current -> current == null
                ? ProviderDefaults.none()
                : current.providers(), bytes -> bytes == null
                ? MachineConfigurationCodec.create(providers)
                : MachineConfigurationCodec.write(storeFile.store(), bytes, providers, revision + 1, integrityKey,
                audit));
    }

    /**
     * Records how a start takes its documents, the machine's {@code sources.documents_mode}, and increments the
     * revision.
     *
     * @param mode     the mode the machine's settings recorded
     * @param revision the revision the caller read
     * @throws SettingsConflict       if the document holds another revision than {@code revision}
     * @throws StoreRefusal           if the document is unreadable or in another format version
     * @throws UncheckedIOException   if the document cannot be read or written,
     *                                or a stopped write of the provider catalogue cannot be settled
     * @throws InternalFaultException if the lock of the document must not be acquired by the transaction
     */
    public void writeDocumentsMode(DocumentsMode mode, long revision) {
        Objects.requireNonNull(mode, "mode");
        transact(revision,
                current -> current == null || current.documentsMode() == null
                        ? DocumentsMode.DEFAULT
                        : current.documentsMode(),
                bytes -> bytes == null
                        ? MachineConfigurationCodec.createDocumentsMode(mode)
                        : MachineConfigurationCodec.writeDocumentsMode(storeFile.store(), bytes, mode,
                        revision + 1, integrityKey, audit));
    }

    /**
     * Records the durations of the one cleanup, the machine's {@code cleanup} member, and increments the revision.
     *
     * @param durations the durations the machine's settings recorded
     * @param revision  the revision the caller read
     * @throws SettingsConflict       if the document holds another revision than {@code revision}
     * @throws StoreRefusal           if the document is unreadable or in another format version
     * @throws UncheckedIOException   if the document cannot be read or written,
     *                                or a stopped write of the provider catalogue cannot be settled
     * @throws InternalFaultException if the lock of the document must not be acquired by the transaction
     */
    public void writeCleanupDurations(CleanupDurations durations, long revision) {
        Objects.requireNonNull(durations, "durations");
        transact(revision,
                current -> current == null || current.cleanup() == null
                        ? CleanupDurations.defaults()
                        : current.cleanup(),
                bytes -> bytes == null
                        ? MachineConfigurationCodec.createCleanup(durations)
                        : MachineConfigurationCodec.writeCleanup(storeFile.store(), bytes, durations,
                        revision + 1, integrityKey, audit));
    }

    /**
     * Records the machine's default of each plan behaviour axis, {@code plan_defaults}, and increments the revision.
     *
     * @param defaults the plan defaults the machine's settings recorded
     * @param revision the revision the caller read
     * @throws SettingsConflict       if the document holds another revision than {@code revision}
     * @throws StoreRefusal           if the document is unreadable or in another format version
     * @throws UncheckedIOException   if the document cannot be read or written,
     *                                or a stopped write of the provider catalogue cannot be settled
     * @throws InternalFaultException if the lock of the document must not be acquired by the transaction
     */
    public void writePlanDefaults(PlanDefaults defaults, long revision) {
        Objects.requireNonNull(defaults, "defaults");
        transact(revision,
                current -> current == null || current.planDefaults() == null
                        ? PlanDefaults.shipped()
                        : current.planDefaults(),
                bytes -> bytes == null
                        ? MachineConfigurationCodec.createPlanDefaults(defaults)
                        : MachineConfigurationCodec.writePlanDefaults(storeFile.store(), bytes, defaults,
                        revision + 1, integrityKey, audit));
    }

    /**
     * Records the machine's speech transcription value, {@code transcribe}, and increments the revision.
     *
     * @param transcribe the transcription value the machine's settings recorded
     * @param revision   the revision the caller read
     * @throws SettingsConflict       if the document holds another revision than {@code revision}
     * @throws StoreRefusal           if the document is unreadable or in another format version
     * @throws UncheckedIOException   if the document cannot be read or written,
     *                                or a stopped write of the provider catalogue cannot be settled
     * @throws InternalFaultException if the lock of the document must not be acquired by the transaction
     */
    public void writeTranscribe(TranscribeConfiguration transcribe, long revision) {
        Objects.requireNonNull(transcribe, "transcribe");
        transact(revision,
                current -> current == null || current.transcribe() == null
                        ? TranscribeConfiguration.off()
                        : current.transcribe(),
                bytes -> bytes == null ? MachineConfigurationCodec.createTranscribe(transcribe)
                        : MachineConfigurationCodec.writeTranscribe(storeFile.store(), bytes, transcribe,
                        revision + 1, integrityKey, audit));
    }

    /**
     * Reads the machine's ecosystems, the document without its lock as in {@link #read()}. A document in
     * which only this member is invalid is answered with the defect and its revision, so that the operator sees what is
     * wrong and {@link #writeEcosystems(Set, long)} can replace the member. The member stays invalid for
     * {@link #read()} and for every other write, which refuse the document.
     *
     * @return the ecosystems, or {@code general} alone with the defect of the member; the revision is
     *         {@value #NO_DOCUMENT} if the document does not exist
     * @throws StoreRefusal         if the document is in another format version or unreadable in another member
     * @throws UncheckedIOException if the document exists and cannot be read,
     *                              or a stopped write of the provider catalogue cannot be settled
     */
    public MachineEcosystems readEcosystems() {
        return StoreSnapshot.read(storeFile.store()).content()
                .map(document -> withCatalogue(() -> ecosystems(document))).orElseGet(() -> ecosystems(null));
    }

    /**
     * Records the machine's {@code ecosystems}, {@code general} always among them, and increments the revision. The
     * member the document holds is replaced unread, so this write repairs an invalid one.
     *
     * @param ecosystems the ecosystems the operator chose
     * @param revision   the revision {@link #readEcosystems()} answered
     * @throws IllegalArgumentException if the set holds a value that is no ecosystem id; the document is not read then
     * @throws SettingsConflict         if the document holds another revision than {@code revision}, with the current
     *                                  {@link MachineEcosystems}
     * @throws StoreRefusal             if the document is in another format version or unreadable in another member
     * @throws UncheckedIOException     if the document cannot be read or written,
     *                                  or a stopped write of the provider catalogue cannot be settled
     * @throws InternalFaultException   if the lock of the document must not be acquired by the transaction
     */
    public void writeEcosystems(Set<String> ecosystems, long revision) {
        var normalized = MachineConfigurationCodec.normalizedEcosystems(
                Objects.requireNonNull(ecosystems, "ecosystems"));
        try (var transaction = lockManager.openTransaction()) {
            settleCatalogue(transaction);
            transaction.acquire(storeFile.lockKey());
            var document = storeFile.read(transaction).orElse(null);
            var current = ecosystems(document);
            if (current.revision() != revision) {
                throw new SettingsConflict(storeFile.store(), revision, current.revision(), current);
            }
            storeFile.write(transaction, document == null ? MachineConfigurationCodec.createEcosystems(normalized)
                    : MachineConfigurationCodec.writeEcosystems(storeFile.store(), document, normalized, revision + 1,
                    integrityKey, audit));
        }
    }

    private MachineEcosystems ecosystems(byte @Nullable [] document) {
        return document == null
                ? new MachineEcosystems(Set.of(MachineConfigurationCodec.GENERAL_ECOSYSTEM), null, NO_DOCUMENT)
                : MachineConfigurationCodec.readEcosystems(storeFile.store(), document, integrityKey, audit);
    }

    /**
     * Narrows the machine's allowed transcription methods to the project's chosen subset; the caller is the
     * project-configuration merge the specification names.
     *
     * @param snapshot the machine configuration read
     * @param chosen   the methods the project chose
     * @return the project's narrowed methods
     * @throws IllegalArgumentException with {@link de.planmarshall.core.config.TranscribeMethods#INVALID_ARGUMENTS}
     *                                  when a chosen method is not one the machine allows
     */
    public TranscribeMethods projectMethods(Snapshot snapshot, List<String> chosen) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(chosen, "chosen");
        return snapshot.transcribe().narrow(chosen);
    }

    /**
     * Writes one member in the document's transaction: it reads the document again, refuses a revision the document
     * moved past, and writes what {@code composer} returns.
     *
     * @param <T>          the type of the member written
     * @param revision     the revision the caller read
     * @param currentValue the current value of the member, for the refusal
     * @param composer     the new document, from the document as read ({@code null} when it does not exist)
     */
    private <T> void transact(long revision, Function<MachineConfigurationCodec.@Nullable Document, T> currentValue,
            Composer composer) {
        try (var transaction = lockManager.openTransaction()) {
            settleCatalogue(transaction);
            transaction.acquire(storeFile.lockKey());
            var document = storeFile.read(transaction);
            var current = document.map(bytes -> MachineConfigurationCodec.read(storeFile.store(), bytes,
                    integrityKey, audit)).orElse(null);
            var currentRevision = current == null ? NO_DOCUMENT : current.revision();
            if (currentRevision != revision) {
                throw new SettingsConflict(storeFile.store(), revision, currentRevision, currentValue.apply(current));
            }
            storeFile.write(transaction, composer.compose(document.orElse(null)));
        }
    }

    /** Reads under the lock of the catalogues, with the stopped writes of the provider catalogue settled. */
    private <T> T withCatalogue(Supplier<T> reading) {
        try (var transaction = lockManager.openTransaction()) {
            settleCatalogue(transaction);
            return reading.get();
        }
    }

    /** Takes the lock of the catalogues, which comes before the one of this store, and settles the level file. */
    private void settleCatalogue(LockTransaction transaction) {
        transaction.acquire(LockKey.catalogues(root));
        ProviderCatalogue.settle(transaction, root);
    }

    /** Composes the new document from the document as read, or from none. */
    @FunctionalInterface
    private interface Composer {

        /**
         * @param document the document as read; {@code null} when it does not exist
         * @return the document to write
         */
        byte[] compose(byte @Nullable [] document);
    }

    /** @return the document file, absolute and normalized */
    public Path store() {
        return storeFile.store();
    }
}
