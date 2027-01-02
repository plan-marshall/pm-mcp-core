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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The reader of the machine host-tools store (Store Schemas § Machine Host Tools): a valid store yields the enrolled
 * tool whose file still matches its recorded digest, while a store outside the closed shape names no tool at all.
 * <p>
 * Contract literals that stay: the store's member and wire names, the digest shape and the date-time format of
 * {@code enrolled_at}.
 */
@DisplayName("Machine host tools store")
class MachineHostToolsTest {

    @TempDir
    Path base;

    @Test
    @DisplayName("a valid store yields the enrolled tool whose digest matches")
    void validStoreYieldsTool() throws Exception {
        var tool = executable("rg");
        writeStore("""
                {"format_version":1,"revision":1,"tools":{"rg":{"executable_path":"%s","sha256":"%s",\
                "version":"1.0.0","enrolled_at":"2026-12-30T00:00:00Z"}}}
                """.formatted(tool, digest(tool)));

        var tools = MachineHostTools.read(base);

        assertAll("the enrolled tool is read",
                () -> assertEquals(1, tools.size(), "exactly one tool is enrolled"),
                () -> assertEquals(tool, tools.get("rg"), "the tool path is the enrolled path"));
    }

    @Test
    @DisplayName("a malformed enrolled_at refuses the whole store")
    void malformedEnrolledAtRefusesStore() throws Exception {
        var tool = executable("rg");
        writeStore("""
                {"format_version":1,"revision":1,"tools":{"rg":{"executable_path":"%s","sha256":"%s",\
                "version":"1.0.0","enrolled_at":"yesterday"},"gh":{"executable_path":"%s","sha256":"%s",\
                "version":"1.0.0","enrolled_at":"2026-12-30T00:00:00Z"}}}
                """.formatted(tool.toAbsolutePath(), digest(tool), tool.toAbsolutePath(), digest(tool)));

        assertTrue(MachineHostTools.read(base).isEmpty(), "the whole store names no tool");
    }

    @Test
    @DisplayName("an entry with a missing member refuses the whole store")
    void missingMemberRefusesStore() throws Exception {
        var tool = executable("rg");
        writeStore("""
                {"format_version":1,"revision":1,"tools":{"rg":{"executable_path":"%s","sha256":"%s",\
                "enrolled_at":"2026-12-30T00:00:00Z"}}}
                """.formatted(tool.toAbsolutePath(), digest(tool)));

        assertTrue(MachineHostTools.read(base).isEmpty(), "the malformed entry refuses every tool");
    }

    private Path executable(String name) throws IOException {
        var tool = Files.createDirectories(base.resolve("tools")).resolve(name);
        Files.writeString(tool, "#!/bin/sh\n");
        return tool.toAbsolutePath();
    }

    private static String digest(Path tool) {
        return HarnessVerifier.digestExecutable(tool).orElseThrow();
    }

    private void writeStore(String content) throws IOException {
        Files.writeString(base.resolve(MachineHostTools.FILE), content);
    }
}
