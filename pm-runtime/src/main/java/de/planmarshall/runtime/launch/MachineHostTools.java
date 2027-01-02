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
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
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
 * A file that is absent, unreadable or outside the closed shape — format version 1, the closed tool names, and for every
 * entry the exact four required members, an absolute executable path, a digest of the recorded shape, a nonblank version
 * and an ISO date-time {@code enrolled_at} — names no tool, so a malformed entry refuses the whole store and a harness
 * whose helper needs one is not eligible ({@code helper_tool_missing}) rather than receiving an unverified path. A
 * well-shaped entry whose executable no longer matches its recorded digest is left out of the returned map. The HMAC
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

    private static final String EXECUTABLE_PATH = "executable_path";

    private static final String SHA256 = "sha256";

    private static final String VERSION = "version";

    private static final String ENROLLED_AT = "enrolled_at";

    private static final Set<String> ENTRY_MEMBERS = Set.of(EXECUTABLE_PATH, SHA256, VERSION, ENROLLED_AT);

    private static final Set<String> TOP_MEMBERS = Set.of("format_version", "revision", "tools");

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
            if (!document.members().keySet().equals(TOP_MEMBERS)) {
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
                if (!TOOL_NAMES.contains(entry.getKey()) || !entryShapeValid(entry.getValue())) {
                    return Map.of();
                }
            }
            for (var entry : tools.get().members().entrySet()) {
                trustedPath(entry.getValue()).ifPresent(path -> paths.put(entry.getKey(), path));
            }
            return Map.copyOf(paths);
        } catch (IOException | UncheckedIOException | ProfileRefusal | IllegalArgumentException _) {
            return Map.of();
        }
    }

    private static boolean entryShapeValid(JsonNode entry) {
        if (!entry.isObject() || !entry.members().keySet().equals(ENTRY_MEMBERS)) {
            return false;
        }
        var executable = entry.member(EXECUTABLE_PATH).flatMap(JsonNode::text);
        var digest = entry.member(SHA256).flatMap(JsonNode::text);
        var version = entry.member(VERSION).flatMap(JsonNode::text);
        var enrolledAt = entry.member(ENROLLED_AT).flatMap(JsonNode::text);
        return executable.isPresent() && !executable.get().isBlank() && Path.of(executable.get()).isAbsolute()
                && digest.isPresent() && DIGEST.matcher(digest.get()).matches()
                && version.isPresent() && !version.get().isBlank()
                && enrolledAt.isPresent() && validDateTime(enrolledAt.get());
    }

    private static boolean validDateTime(String value) {
        try {
            OffsetDateTime.parse(value);
            return true;
        } catch (DateTimeParseException _) {
            return false;
        }
    }

    private static Optional<Path> trustedPath(JsonNode entry) {
        var executable = entry.member(EXECUTABLE_PATH).flatMap(JsonNode::text).orElseThrow();
        var digest = entry.member(SHA256).flatMap(JsonNode::text).orElseThrow();
        var path = Path.of(executable);
        var current = HarnessVerifier.digestExecutable(path);
        return current.isPresent() && current.get().equals(digest) ? Optional.of(path) : Optional.empty();
    }
}
