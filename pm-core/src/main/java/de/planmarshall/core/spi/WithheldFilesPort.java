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

/**
 * Lists the ignored secret files of projects that a worker must not read (PM-SEC-5; Job Runtime Specification § Worker
 * Read Set, _Ignored secret files are withheld_): the files git ignores and does not track and whose name is on the
 * compiled list below. The operator keeps such a file to run the project, and no plan commits it.
 * <p>
 * The port exists because the runtime, which asks at every worker start, holds no git; its adapter is
 * {@code GitWithheldFiles} of {@code pm-provider-git}.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface WithheldFilesPort {

    /**
     * Whether a file name is on the compiled list: {@code .env*}, {@code *.pem} and {@code *.key}.
     *
     * @param fileName the last name of a path, at any depth
     * @return whether an ignored file of this name is withheld
     */
    static boolean isSecretName(String fileName) {
        return fileName.startsWith(".env") || fileName.endsWith(".pem") || fileName.endsWith(".key");
    }

    /**
     * Lists the withheld files of project roots: of each root's checkout, of every linked worktree below one, and of
     * every repository within them, a submodule or an untracked clone, by that repository's own rules. A directory git
     * ignores as a whole is not searched, one that is deleted while the listing runs holds no file, a tracked file is
     * never listed, and a symbolic link is listed together with the untracked file it names where that file lies in one
     * of the checkouts read. A root without git has no ignored file.
     * <p>
     * One place is listed by name alone: a worktree of the product that waits below {@code .marshall/local/renewals/} on
     * its way to another file system is none of git any more, so each file there with the name of a secret is listed, a
     * tracked one and one in a directory git ignored included.
     *
     * @param projectRoots the absolute project roots a worker reads
     * @return the absolute paths of the files, sorted, each once
     * @throws IOException if a listing cannot be read, so that no worker starts with an incomplete one
     */
    List<Path> withheldFiles(List<Path> projectRoots) throws IOException;
}
