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

import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import lombok.experimental.UtilityClass;

/**
 * Holds the advisory lock of a git-metadata baseline from a second process, so a test can prove that this runtime's
 * read-modify-write is bounded: the process prints {@code locked} once it holds the lock and keeps it for the number of
 * milliseconds its second argument names.
 *
 * @since 0.1
 */
@UtilityClass
public final class GitMetadataLockHolder {

    /**
     * @param arguments the lock file and how long to hold it, in milliseconds
     * @throws Exception if the lock cannot be taken or the wait is interrupted
     */
    // java:S1481 and java:S2925 do not apply: the fixture holds the lock it acquired for a bounded time
    @SuppressWarnings({"java:S1481", "java:S2925"})
    public static void main(String[] arguments) throws Exception {
        try (var channel = FileChannel.open(Path.of(arguments[0]),
                     StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = channel.lock()) {
            // the handshake line of a fixture process, read by the test that started it, not the runtime's log
            // cui-rewrite:disable CuiLoggerStandardsRecipe
            System.out.println("locked");
            System.out.flush();
            Thread.sleep(Long.parseLong(arguments[1]));
        }
    }
}
