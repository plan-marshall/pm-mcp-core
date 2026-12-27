/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The effective catalogue of a project (Domain Extensions § The Published View): its name, its canonical digest, its
 * effective records (the enabled ones, in key order), the records a level switched off, what the load found of each
 * level's file, and the refused entries with their findings.
 * <p>
 * {@link #records()} is the catalogue in force: every reader that acts on a catalogue reads it, and no record with
 * {@code enabled: false} is in it. {@link #switchedOff()} holds those records apart, for the operator's client alone,
 * which shows what was switched off and at which level; the digest does not cover them.
 *
 * @param name        the catalogue's name
 * @param digest      the canonical digest over the effective records, 64 lowercase hexadecimal digits
 * @param records     the effective enabled records in key order
 * @param switchedOff the records switched off with {@code enabled: false}, in key order, with their members and
 *                    levels; {@code null} is read as none
 * @param levelFiles  what the load found of the machine's and, where a project was asked for, the project's level
 *                    file, in level order; {@code null} is read as none, for a catalogue that reads no level file
 * @param refused     the refused entries with their findings
 * @since 0.1
 */
@Builder
@SuppressWarnings("java:S6213") // the specification calls every catalogue entry a record
public record Catalogue(String name, String digest, List<EffectiveRecord> records,
@Nullable List<EffectiveRecord> switchedOff, @Nullable List<CatalogueLevelFile> levelFiles,
List<CatalogueFinding> refused) {

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if a record in force is switched off, a switched-off record is enabled, or a
     *                                  level is named twice
     */
    public Catalogue {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(digest, "digest");
        records = records.stream().sorted(Comparator.comparing(EffectiveRecord::key)).toList();
        switchedOff = switchedOff == null ? List.of()
                : switchedOff.stream().sorted(Comparator.comparing(EffectiveRecord::key)).toList();
        levelFiles = levelFiles == null ? List.of()
                : levelFiles.stream().sorted(Comparator.comparing(CatalogueLevelFile::level)).toList();
        refused = List.copyOf(Objects.requireNonNull(refused, "refused"));
        if (!records.stream().allMatch(EffectiveRecord::enabled)) {
            throw new IllegalArgumentException("A record in force is enabled");
        }
        if (switchedOff.stream().anyMatch(EffectiveRecord::enabled)) {
            throw new IllegalArgumentException("A switched-off record is not enabled");
        }
        if (levelFiles.stream().map(CatalogueLevelFile::level).distinct().count() != levelFiles.size()) {
            throw new IllegalArgumentException("A level has one file");
        }
    }

    /**
     * @param level a level
     * @return what the load found of the level's file, or empty for a level the load did not read
     */
    public Optional<CatalogueLevelFile> levelFile(CatalogueLevel level) {
        return Objects.requireNonNull(levelFiles, "levelFiles").stream().filter(file -> file.level() == level)
                .findFirst();
    }

    /**
     * @param key a record key
     * @return the effective record of the key, or empty when the effective catalogue holds none
     */
    public Optional<EffectiveRecord> record(String key) {
        return records.stream().filter(record -> record.key().equals(key)).findFirst();
    }

    /**
     * @return the keys of the effective records
     */
    public List<String> keys() {
        return records.stream().map(EffectiveRecord::key).toList();
    }
}
