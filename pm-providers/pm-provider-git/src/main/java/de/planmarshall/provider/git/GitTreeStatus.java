/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git;

import de.cuioss.git.document.core.GitResult;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

import de.planmarshall.core.spi.TreeStatusPort;
import de.planmarshall.provider.git.GitOperations.StatusInput;

/**
 * The git adapter of {@link TreeStatusPort}: the status and the digest of {@link GitOperations} and the ignored secret
 * files {@link GitWithheldFiles} finds. A repository whose status the operations refuse, as one with a filter driver,
 * cannot be read.
 *
 * @since 0.1
 */
public final class GitTreeStatus implements TreeStatusPort {

    private final GitOperations git;

    /** @param git the operations the tree is read with */
    public GitTreeStatus(GitOperations git) {
        this.git = Objects.requireNonNull(git, "git");
    }

    @Override
    public TreeStatus read(Path tree) throws IOException {
        var status = value(git.status(new StatusInput(tree, false)), tree);
        var changed = new TreeSet<>(status.changed());
        changed.addAll(status.deleted());
        changed.addAll(status.conflicting());
        var root = tree.toRealPath();
        return TreeStatus.builder()
                .worktreeSha(value(git.worktreeSha(tree), tree).digest())
                .changed(List.copyOf(changed))
                .untracked(List.copyOf(status.untracked()))
                .secrets(new GitWithheldFiles(git).withheldFiles(List.of(tree)).stream()
                        .map(file -> root.relativize(file).toString()).toList())
                .build();
    }

    private static <T> T value(GitResult<T> result, Path tree) throws IOException {
        if (!result.isOk()) {
            throw new IOException("git cannot report the working tree %s: %s (%s)".formatted(tree, result.outcome(),
                    result.detail()));
        }
        return Objects.requireNonNull(result.value());
    }
}
