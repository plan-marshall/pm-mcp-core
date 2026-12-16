/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import java.util.Optional;

/**
 * The port that reads a file's raw bytes at a commit (Store Schemas § Located Finding Grounding).
 * <p>
 * It is the seam through which {@link FindingGrounding} checks a finding's location at its {@code raised_at_head},
 * never from the working tree. The adapter is owed to the assembly and reads the raw blob of a path at a commit of a
 * repository through the existing {@code GitOperations.readFile} with the {@code commonDir} that {@code open}
 * documents (PLAN-PV-01 deliverable 3); this contract names only the read.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface CommitFileReader {

    /**
     * Reads the raw bytes of a file at a commit.
     *
     * @param commitSha the full id of the commit
     * @param filePath  the repository-relative path of the file
     * @return the raw bytes of the blob; empty when the commit or the path is not a file at that commit
     */
    Optional<byte[]> readAtCommit(String commitSha, String filePath);
}
