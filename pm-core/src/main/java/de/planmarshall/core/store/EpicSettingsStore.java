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

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.CompiledDefaults;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.spi.EpicSettingsSource;

/**
 * The reader and writer of a project's three epic settings, the {@code settings.epic} member of its
 * {@code local-config.json} (Store Schemas § Operator Local Configuration, {@code epic-defaults}; Model Work § Epic
 * Workflow): {@code parallelization_scope} at least 1 (compiled default {@code 1}), {@code auto_start} (default
 * {@code true}), and {@code overlap_max_files} 0 to 20 (default {@code 0}). None is asked at an epic's start.
 * <p>
 * Each value falls back to the machine's {@code project_defaults} value, which the store takes as an input and never
 * reads from {@code machine-config.json}, and then to the compiled default of the configuration model's table. The
 * store implements {@link EpicSettingsSource}, which {@code PLAN-CL-08}'s epic reads.
 * <p>
 * The store never creates the operator's file. A write is one short transaction on the project's local-configuration
 * lock: it reads the document, checks that the caller's revision is the one the document holds, replaces the
 * {@code settings.epic} block, increments the document's {@code revision} and writes the document back, so every
 * other member, {@code settings.qualification} included, survives byte-equal. A write against an older revision is
 * refused with a {@link StoreRefusal} of outcome {@link StoreRefusal.Outcome#CONFLICT conflict}.
 *
 * @since 0.1
 */
public final class EpicSettingsStore implements EpicSettingsSource {

    /** The format version of the operator's local configuration document that is read and written. */
    public static final int FORMAT_VERSION = 1;

    /** The compiled default of {@code epic.parallelization_scope}. */
    public static final int DEFAULT_PARALLELIZATION_SCOPE = 1;

    /** The compiled default of {@code epic.auto_start}. */
    public static final boolean DEFAULT_AUTO_START = true;

    /** The compiled default of {@code epic.overlap_max_files}. */
    public static final int DEFAULT_OVERLAP_MAX_FILES = 0;

    /** The upper bound of {@code epic.overlap_max_files}. */
    public static final int MAX_OVERLAP_MAX_FILES = 20;

    private static final long NO_DOCUMENT = 0L;

    private final AtomicStoreFile storeFile;
    private final LockManager lockManager;
    private final MachineDefaults machineDefaults;

    /**
     * The machine's {@code project_defaults} values for the three epic settings, as the caller read them; a member
     * may be absent.
     *
     * @param parallelizationScope the machine value; {@code null} when unset
     * @param autoStart            the machine value; {@code null} when unset
     * @param overlapMaxFiles      the machine value; {@code null} when unset
     * @since 0.1
     */
    @Builder
    public record MachineDefaults(@Nullable Integer parallelizationScope, @Nullable Boolean autoStart,
    @Nullable Integer overlapMaxFiles) {

        /** @return no machine defaults: every value falls to the compiled default */
        public static MachineDefaults none() {
            return new MachineDefaults(null, null, null);
        }
    }

    /**
     * The three epic settings, validated against their bounds.
     *
     * @param parallelizationScope at least 1
     * @param autoStart            whether the epic starts its rows by itself
     * @param overlapMaxFiles      0 to 20
     * @since 0.1
     */
    public record Settings(int parallelizationScope, boolean autoStart, int overlapMaxFiles) {

        /**
         * @throws IllegalArgumentException if a value lies outside its bound
         */
        public Settings {
            if (parallelizationScope < 1) {
                throw new IllegalArgumentException(
                        "'parallelization_scope' is at least 1: " + parallelizationScope);
            }
            if (overlapMaxFiles < 0 || overlapMaxFiles > MAX_OVERLAP_MAX_FILES) {
                throw new IllegalArgumentException(
                        "'overlap_max_files' is 0 to " + MAX_OVERLAP_MAX_FILES + ": " + overlapMaxFiles);
            }
        }
    }

    /**
     * What a read of the settings found: the resolved settings and the revision the document carries.
     *
     * @param settings the resolved settings
     * @param revision the document's revision; {@value #NO_DOCUMENT} when the document does not exist
     * @since 0.1
     */
    public record Snapshot(Settings settings, long revision) {

        /** @throws NullPointerException if the settings are {@code null} */
        public Snapshot {
            Objects.requireNonNull(settings, "settings");
        }
    }

    /**
     * @param storeFile       the local-configuration file with the key of the local-configuration lock
     * @param lockManager     the lock manager of the runtime
     * @param machineDefaults the machine's {@code project_defaults} values
     * @throws IllegalArgumentException if the key of the store file is not the local-configuration lock of a project
     */
    public EpicSettingsStore(AtomicStoreFile storeFile, LockManager lockManager, MachineDefaults machineDefaults) {
        this.storeFile = Objects.requireNonNull(storeFile, "storeFile");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.machineDefaults = Objects.requireNonNull(machineDefaults, "machineDefaults");
        if (storeFile.lockKey().level() != LockLevel.LOCAL_CONFIGURATION) {
            throw new IllegalArgumentException(
                    "The epic settings are guarded by the local-configuration lock: "
                            + storeFile.lockKey().lockFile());
        }
    }

    /**
     * Reads the settings and the document's revision without a lock.
     *
     * @return the resolved settings and the revision
     * @throws StoreRefusal         if the document is unreadable or of another format version
     * @throws UncheckedIOException if the document exists and cannot be read
     */
    public Snapshot read() {
        return StoreSnapshot.read(storeFile.store()).content()
                .map(document -> resolve(EpicSettingsCodec.read(storeFile.store(), document)))
                .orElseGet(() -> resolve(EpicSettingsCodec.Document.absent()));
    }

    private Snapshot resolve(EpicSettingsCodec.Document document) {
        var scope = document.parallelizationScope() != null ? document.parallelizationScope()
                : machineDefaults.parallelizationScope() != null ? machineDefaults.parallelizationScope()
                : compiledScope();
        var auto = document.autoStart() != null ? document.autoStart()
                : machineDefaults.autoStart() != null ? machineDefaults.autoStart() : compiledAutoStart();
        var overlap = document.overlapMaxFiles() != null ? document.overlapMaxFiles()
                : machineDefaults.overlapMaxFiles() != null ? machineDefaults.overlapMaxFiles()
                : compiledOverlapMaxFiles();
        return new Snapshot(new Settings(scope, auto, overlap), document.revision());
    }

    /**
     * Replaces the epic settings in one transaction on the lock of the document and increments its revision.
     *
     * @param settings the settings
     * @param revision the revision the caller read
     * @throws StoreRefusal           as {@link StoreRefusal.Outcome#CONFLICT conflict} if the document holds another
     *                                revision than {@code revision}; if the document is unreadable, of another format
     *                                version, or absent
     * @throws UncheckedIOException   if the document cannot be read or written
     * @throws InternalFaultException if the lock of the document must not be acquired by the transaction
     */
    public void write(Settings settings, long revision) {
        Objects.requireNonNull(settings, "settings");
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            var document = storeFile.read(transaction)
                    .orElseThrow(() -> StoreRefusal.absent(storeFile.store(), FORMAT_VERSION));
            var current = EpicSettingsCodec.read(storeFile.store(), document).revision();
            if (current != revision) {
                throw StoreRefusal.conflict(storeFile.store(), revision, current);
            }
            storeFile.write(transaction, EpicSettingsCodec.write(storeFile.store(), document, settings));
        }
    }

    @Override
    public int parallelizationScope() {
        return read().settings().parallelizationScope();
    }

    @Override
    public boolean autoStart() {
        return read().settings().autoStart();
    }

    @Override
    public int overlapMaxFiles() {
        return read().settings().overlapMaxFiles();
    }

    /** @return the document file, absolute and normalized */
    public Path store() {
        return storeFile.store();
    }

    private static int compiledScope() {
        return CompiledDefaults.valueOf("local-config.epic.parallelization_scope")
                .filter(node -> node.isInteger())
                .map(node -> Math.toIntExact(node.integerValue().orElseThrow()))
                .orElse(DEFAULT_PARALLELIZATION_SCOPE);
    }

    private static boolean compiledAutoStart() {
        return CompiledDefaults.valueOf("local-config.epic.auto_start")
                .filter(node -> node.isBoolean())
                .flatMap(JsonNode::booleanValue)
                .orElse(DEFAULT_AUTO_START);
    }

    private static int compiledOverlapMaxFiles() {
        return CompiledDefaults.valueOf("local-config.epic.overlap_max_files")
                .filter(node -> node.isInteger())
                .map(node -> Math.toIntExact(node.integerValue().orElseThrow()))
                .orElse(DEFAULT_OVERLAP_MAX_FILES);
    }
}
