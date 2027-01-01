/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.launch;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;

/**
 * The machine's enrolled host tools, {@code <PM_MCP_BASE>/host-tools.json} (Store Schemas § Machine Host Tools): the
 * read side the launch and the harness listing use to render a helper variable to its enrolled tool's absolute path.
 * A file that is absent, unreadable, outside the closed shape (format version 1, the closed tool names, the four
 * required entry members) or whose tool file no longer carries its recorded digest names no tool, so a harness whose
 * helper needs one is not eligible ({@code helper_tool_missing}) rather than receiving an unverified path. The HMAC
 * sidecar check belongs to the machine host-tools store, which the assembly owns; this reader takes only tools whose
 * recorded digest the executable still matches.
 *
 * @since 0.1
 */
@UtilityClass
public class MachineHostTools {

    /** The file name of the machine host tools store below the base directory. */
    public static final String FILE = "host-tools.json";

    private static final Set<String> TOOL_NAMES = Set.of("git", "gh", "glab", "rg");

    private static final Set<String> ENTRY_MEMBERS = Set.of("executable_path", "sha256", "version", "enrolled_at");

    private static final Pattern DIGEST = Pattern.compile("^[0-9a-f]{64}$");

    /**
     * @param base the runtime base directory {@code <PM_MCP_BASE>}
     * @return the enrolled tools' absolute executable paths by name; empty when the store is absent or unreadable
     */
    public static Map<String, Path> read(Path base) {
        var file = base.resolve(FILE);
        if (!Files.isRegularFile(file)) {
            return Map.of();
        }
        try {
            var document = JsonDocument.parse(Files.readAllBytes(file), FILE);
            if (!document.members().keySet().equals(Set.of("format_version", "revision", "tools"))) {
                return Map.of();
            }
            var formatVersion = document.member("format_version").map(JsonNode::integerValue);
            if (formatVersion.isEmpty() || formatVersion.get().isEmpty() || formatVersion.get().getAsLong() != 1L) {
                return Map.of();
            }
            var revision = document.member("revision").map(JsonNode::integerValue);
            if (revision.isEmpty() || revision.get().isEmpty() || revision.get().getAsLong() < 0L) {
                return Map.of();
            }
            var tools = document.member("tools");
            if (tools.isEmpty() || !tools.get().isObject()) {
                return Map.of();
            }
            var paths = new LinkedHashMap<String, Path>();
            for (var entry : tools.get().members().entrySet()) {
                if (!TOOL_NAMES.contains(entry.getKey())) {
                    return Map.of();
                }
                trustedPath(entry.getValue()).ifPresent(path -> paths.put(entry.getKey(), path));
            }
            return Map.copyOf(paths);
        } catch (IOException | UncheckedIOException | ProfileRefusal | IllegalArgumentException _) {
            return Map.of();
        }
    }

    private static Optional<Path> trustedPath(JsonNode entry) {
        if (!entry.isObject() || !entry.members().keySet().equals(ENTRY_MEMBERS)) {
            return Optional.empty();
        }
        var executable = entry.member("executable_path").flatMap(JsonNode::text);
        var digest = entry.member("sha256").flatMap(JsonNode::text);
        var version = entry.member("version").flatMap(JsonNode::text);
        var enrolledAt = entry.member("enrolled_at").flatMap(JsonNode::text);
        if (executable.isEmpty() || digest.isEmpty() || version.isEmpty() || version.get().isBlank()
                || enrolledAt.isEmpty() || enrolledAt.get().isBlank()
                || !DIGEST.matcher(digest.get()).matches()) {
            return Optional.empty();
        }
        var path = Path.of(executable.get());
        if (!path.isAbsolute()) {
            return Optional.empty();
        }
        var current = HarnessVerifier.digestExecutable(path);
        return current.isPresent() && current.get().equals(digest.get()) ? Optional.of(path) : Optional.empty();
    }
}
