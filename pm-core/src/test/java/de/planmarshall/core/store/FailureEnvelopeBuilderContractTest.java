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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.FailureEnvelope.FailureClass;

@DisplayName("Failure envelope builder contract")
class FailureEnvelopeBuilderContractTest {

    @Test
    @DisplayName("the builder builds the constructor's failure envelope")
    void builderBuildsFailureEnvelope() {
        var fingerprint = "0".repeat(64);
        var recordedAt = Instant.parse("2026-10-22T10:00:00Z");
        var canonical = new FailureEnvelope("FL-1", "b-0123456789abcdef", "build-verify", FailureClass.BUILD,
                "compile", "maven", "Main.java", 10, "cannot find symbol", fingerprint,
                "pm://plan/p-1/builds/b-0123456789abcdef/log", false, "verify", false, recordedAt);

        var built = FailureEnvelope.builder()
                .failureId(canonical.failureId())
                .gatherJobId(canonical.gatherJobId())
                .gatherStateId(canonical.gatherStateId())
                .failureClass(canonical.failureClass())
                .kind(canonical.kind())
                .source(canonical.source())
                .file(canonical.file())
                .line(canonical.line())
                .message(canonical.message())
                .fingerprint(canonical.fingerprint())
                .excerptUri(canonical.excerptUri())
                .baseline(canonical.baseline())
                .gate(canonical.gate())
                .waivable(canonical.waivable())
                .recordedAt(canonical.recordedAt())
                .build();

        String gatherJobId = canonical.gatherJobId();
        String gatherStateId = canonical.gatherStateId();
        FailureClass failureClass = canonical.failureClass();
        String kind = canonical.kind();
        String source = canonical.source();
        String file = canonical.file();
        Integer line = canonical.line();
        String message = canonical.message();
        String excerptUri = canonical.excerptUri();
        boolean baseline = canonical.baseline();
        String gate = canonical.gate();
        boolean waivable = canonical.waivable();
        var fromConstructor = assertThrows(NullPointerException.class,
                () -> new FailureEnvelope(null, gatherJobId, gatherStateId, failureClass, kind, source, file, line,
                        message, fingerprint, excerptUri, baseline, gate, waivable, recordedAt),
                "constructor refuses an absent failure id");
        var incomplete = FailureEnvelope.builder()
                .gatherJobId(canonical.gatherJobId())
                .gatherStateId(canonical.gatherStateId())
                .failureClass(canonical.failureClass())
                .kind(canonical.kind())
                .source(canonical.source())
                .file(canonical.file())
                .line(canonical.line())
                .message(canonical.message())
                .fingerprint(canonical.fingerprint())
                .excerptUri(canonical.excerptUri())
                .baseline(canonical.baseline())
                .gate(canonical.gate())
                .waivable(canonical.waivable())
                .recordedAt(canonical.recordedAt());
        var fromBuilder = assertThrows(NullPointerException.class, incomplete::build,
                "builder refuses an absent failure id");

        assertAll(
                () -> assertEquals(canonical, built, "builder should match canonical constructor"),
                () -> assertEquals(fromConstructor.getMessage(), fromBuilder.getMessage(),
                        "both should report the same refusal message"));
    }
}
