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
import java.util.Optional;

/**
 * Reads the base of a plan from the project's git repository (PM-ARCH-5; Phase Workflows § Initial Setup, Base Stamp).
 * No operation touches the files, the index or the {@code HEAD} of a working tree.
 *
 * @since 0.1
 */
public interface BaseRefPort {

    /**
     * @return whether the project has a remote it pushes to
     * @throws IOException if git cannot say
     */
    boolean hasPushRemote() throws IOException;

    /**
     * Fetches one branch of that remote into its remote-tracking branch, and nothing else.
     *
     * @param branch the name of the base branch
     * @throws IOException if the remote cannot be reached or does not have the branch
     */
    void fetch(String branch) throws IOException;

    /**
     * @param branch the name of the base branch
     * @return the commit of its remote-tracking branch; empty where it was never fetched
     * @throws IOException if git cannot say
     */
    Optional<String> remoteTip(String branch) throws IOException;

    /**
     * @param branch the name of the base branch
     * @return the commit of the local branch; empty where there is none
     * @throws IOException if git cannot say
     */
    Optional<String> localTip(String branch) throws IOException;
}
