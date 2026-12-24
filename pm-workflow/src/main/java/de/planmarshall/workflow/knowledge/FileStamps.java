/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.knowledge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;


import lombok.experimental.UtilityClass;

/**
 * The stamp of a file for the knowledge index: its size, modification time and file key, read from the attributes
 * of the path itself without following a link and without opening the file.
 *
 * @since 0.1
 */
@UtilityClass
class FileStamps {

    /** The stamp of a path whose attributes cannot be read. */
    static final String NONE = "none";

    /**
     * @param file a path
     * @return the stamp of the file; {@value #NONE} when its attributes cannot be read
     */
    static String of(Path file) {
        try {
            var attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return attributes.size() + "@" + attributes.lastModifiedTime() + "#" + attributes.fileKey();
        } catch (IOException _) {
            return NONE;
        }
    }
}
