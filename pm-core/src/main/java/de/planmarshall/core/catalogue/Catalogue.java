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

/**
 * The effective catalogue of a project (Domain Extensions § The Published View): its name, its canonical digest, its
 * effective records (the enabled ones, in key order) and the refused entries with their findings.
 *
 * @param name     the catalogue's name
 * @param digest   the canonical digest over the effective records, 64 lowercase hexadecimal digits
 * @param records  the effective enabled records in key order
 * @param refused  the refused entries with their findings
 * @since 0.1
 */
@Builder
@SuppressWarnings("java:S6213") // the specification calls every catalogue entry a record
public record Catalogue(String name, String digest, List<EffectiveRecord> records,
List<CatalogueFinding> refused) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public Catalogue {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(digest, "digest");
        records = records.stream().sorted(Comparator.comparing(EffectiveRecord::key)).toList();
        refused = List.copyOf(Objects.requireNonNull(refused, "refused"));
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
