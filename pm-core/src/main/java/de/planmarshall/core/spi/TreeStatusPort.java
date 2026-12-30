/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.Builder;

/**
 * Reads what somebody left in a linked working tree beside its commit (PM-EXEC-4, PM-SEC-5). The runtime asks before
 * and after the project script that sets a new tree up: before it, whether the tree is still at its commit; after it,
 * whether the script wrote more than ignored files.
 * <p>
 * The port exists because the runtime holds no git; its adapter is {@code GitTreeStatus} of {@code pm-provider-git}.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface TreeStatusPort {

    /**
     * What git reports of a working tree. Every path is relative to the root of the tree and has {@code /} between its
     * names.
     *
     * @param worktreeSha the digest of the working tree
     * @param changed     the tracked files that were changed, deleted or are in conflict, sorted
     * @param untracked   the files git neither tracks nor ignores, sorted
     * @param secrets     the ignored files whose name marks a secret ({@link WithheldFilesPort#isSecretName}), sorted;
     *                    a directory git ignores as a whole is not searched
     * @since 0.1
     */
    @Builder
    record TreeStatus(String worktreeSha, List<String> changed, List<String> untracked, List<String> secrets) {

        /** @throws NullPointerException if a component is {@code null} */
        public TreeStatus {
            Objects.requireNonNull(worktreeSha, "worktreeSha");
            changed = List.copyOf(changed);
            untracked = List.copyOf(untracked);
            secrets = List.copyOf(secrets);
        }

        /** @return whether the tree holds its commit and ignored files that mark no secret, and nothing else */
        public boolean atCommit() {
            return Stream.of(changed, untracked, secrets).allMatch(List::isEmpty);
        }
    }

    /**
     * @param tree the absolute root of a linked working tree
     * @return what git reports of it
     * @throws IOException if git cannot report it, so that nobody takes an unread tree for a clean one
     */
    TreeStatus read(Path tree) throws IOException;
}
