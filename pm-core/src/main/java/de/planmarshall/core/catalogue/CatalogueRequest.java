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

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import javax.crypto.SecretKey;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.service.LockManager;

/**
 * One load of an effective catalogue: the descriptor, the release records and retired keys, the base directory with
 * the machine's and the project's store, the optional integrity key and lock manager, and the audit sink.
 *
 * @param base           the base directory of the runtime
 * @param projectId      the project whose project level is read, or {@code null} for the machine level only
 * @param descriptor     the catalogue's descriptor
 * @param releaseRecords the records the release ships
 * @param retired        the keys the catalogue retired
 * @param integrityKey   the key of the HMAC sidecar of a sealed file, or {@code null} when no sealed file is read
 * @param locks          the lock manager, or {@code null} when the caller holds the lock
 * @param audit          the sink of a tampered-file security record
 * @since 0.1
 */
@Builder(toBuilder = true)
public record CatalogueRequest(Path base, @Nullable String projectId, CatalogueDescriptor descriptor,
List<JsonNode> releaseRecords, Set<String> retired, @Nullable SecretKey integrityKey,
@Nullable LockManager locks, CatalogueAudit audit) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public CatalogueRequest {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(descriptor, "descriptor");
        releaseRecords = List.copyOf(Objects.requireNonNull(releaseRecords, "releaseRecords"));
        retired = Set.copyOf(Objects.requireNonNull(retired, "retired"));
        if (audit == null) {
            audit = CatalogueAudit.NONE;
        }
    }
}
