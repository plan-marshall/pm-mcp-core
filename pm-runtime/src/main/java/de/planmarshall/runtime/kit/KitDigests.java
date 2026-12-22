/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import lombok.experimental.UtilityClass;

/**
 * The digests of an item's content (PM-SKILL-6): per file of a skill, or of the tool list of a server, and the one
 * digest over a skill's files that pins a source without a commit or an archive.
 *
 * @since 0.1
 */
@UtilityClass
public class KitDigests {

    /** The key of the digest of a server's fetched tool list. */
    public static final String TOOL_LIST = "tool_list";

    /** The file every skill has. */
    public static final String SKILL_FILE = "SKILL.md";

    /**
     * The digest over a set of files: the SHA-256 of one line {@code <digest>  <path>} per file, in the order of the
     * paths, so it changes with every added, removed, renamed or changed file and never with the order of reading.
     *
     * @param digests the SHA-256 per path
     * @return the digest, 64 lower-case hexadecimal digits
     */
    public static String treeDigest(Map<String, String> digests) {
        Objects.requireNonNull(digests, "digests");
        var lines = new StringBuilder();
        new TreeMap<>(digests).forEach((path, digest) -> lines.append(digest).append("  ").append(path).append('\n'));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(lines.toString().getBytes(UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java platform has SHA-256", e);
        }
    }
}
