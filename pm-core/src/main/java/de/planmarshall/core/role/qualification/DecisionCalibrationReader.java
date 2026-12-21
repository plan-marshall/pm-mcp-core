/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role.qualification;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import de.planmarshall.core.store.StoreRefusal;

/**
 * Reads the calibration record of one declaration digest (Model Work § Quorum Calibration; Store Schemas § Decision
 * Calibration Record): the project role set first ({@code qualification/decisions/<digest>.json}), else the shipped set
 * supplied by the assembly ({@code classpath:/roles/qualification/decisions/<digest>.json}), else absence.
 * <p>
 * A record the shipped set holds and the codec refuses is a fault of the release: it is reported with its file and the
 * member that does not fit, never skipped as an absent one. The shipped set is read like {@link
 * de.planmarshall.core.role.ShippedRoles} reads its documents, from the classpath resources the assembly supplies.
 * {@link #firstOf} composes sources in lookup order, as {@link QualificationRecords#firstOf} does for a qualification
 * record; {@link #of} composes the project set before the shipped set.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface DecisionCalibrationReader {

    /** The directory of the shipped records below the classpath root. */
    String SHIPPED_DIRECTORY = "roles/qualification/decisions";

    /** The file suffix of a calibration record. */
    String SUFFIX = ".json";

    /** The grammar of a declaration digest: the SHA-256 in 64 lower-case hexadecimal digits. */
    Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");

    /**
     * @param declarationDigest the declaration digest that names the record
     * @return the record of that declaration; empty when no source holds one
     */
    Optional<DecisionCalibrationRecord> lookup(String declarationDigest);

    /**
     * @param store the project role set's calibration store
     * @return a reader of the project set
     */
    static DecisionCalibrationReader project(DecisionCalibrationStore store) {
        Objects.requireNonNull(store, "store");
        return store::lookup;
    }

    /**
     * @param loader the loader of the classpath resources the assembly supplies
     * @return a reader of the shipped set
     */
    static DecisionCalibrationReader shipped(ClassLoader loader) {
        Objects.requireNonNull(loader, "loader");
        return digest -> lookupShipped(loader, digest);
    }

    /**
     * @param store  the project role set's calibration store
     * @param loader the loader of the shipped classpath resources
     * @return the reader that reads the project set first, then the shipped set
     */
    static DecisionCalibrationReader of(DecisionCalibrationStore store, ClassLoader loader) {
        return firstOf(project(store), shipped(loader));
    }

    /**
     * @param sources the readers in lookup order
     * @return a reader that answers with the first record its sources hold
     */
    static DecisionCalibrationReader firstOf(DecisionCalibrationReader... sources) {
        var ordered = List.of(sources);
        return digest -> {
            for (var source : ordered) {
                var found = source.lookup(digest);
                if (found.isPresent()) {
                    return found;
                }
            }
            return Optional.empty();
        };
    }

    private static Optional<DecisionCalibrationRecord> lookupShipped(ClassLoader loader, String declarationDigest) {
        Objects.requireNonNull(declarationDigest, "declarationDigest");
        if (!DIGEST.matcher(declarationDigest).matches()) {
            throw new IllegalArgumentException("Not a declaration digest: " + declarationDigest);
        }
        var fileName = declarationDigest + SUFFIX;
        var resource = SHIPPED_DIRECTORY + "/" + fileName;
        java.net.URL url;
        try {
            url = loader.getResource(resource);
        } catch (RuntimeException e) {
            throw new IllegalStateException(
                    "The shipped decision calibration record '%s' cannot be resolved".formatted(resource), e);
        }
        if (url == null) {
            return Optional.empty();
        }
        byte[] bytes;
        try (var stream = url.openStream()) {
            bytes = stream.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException(
                    "The shipped decision calibration record '%s' cannot be read".formatted(resource), e);
        }
        var file = Path.of(SHIPPED_DIRECTORY, fileName);
        DecisionCalibrationRecord record;
        try {
            record = DecisionCalibrationRecordCodec.read(file, bytes);
        } catch (StoreRefusal refusal) {
            throw new IllegalStateException(
                    "The shipped decision calibration record '%s' is refused: %s".formatted(resource,
                            refusal.getMessage()),
                    refusal);
        }
        if (!record.declarationDigest().equals(declarationDigest)) {
            throw new IllegalStateException(
                    "The shipped decision calibration record '%s' is refused: member 'declaration_digest' names %s"
                            .formatted(resource, record.declarationDigest()));
        }
        return Optional.of(record);
    }
}
