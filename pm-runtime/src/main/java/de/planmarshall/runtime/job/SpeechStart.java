/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.job.ProbeCandidate.DigestedFile;

/**
 * What a speech job runs (Job Runtime Specification § Speech Jobs): the local program verified by its absolute path and
 * SHA-256 digest, its fixed arguments and the recording on its standard input. The job runs in the machine scope
 * under the fixed budget of {@link SpeechBudget}; exit {@code 0} with the text on its standard output is its success
 * marker.
 *
 * @param executable the verified program, by absolute path and SHA-256
 * @param arguments  the fixed arguments after the program
 * @param stdin      the recording on standard input, byte for byte; {@code null} for none
 * @since 0.1
 */
public record SpeechStart(DigestedFile executable, List<String> arguments, byte @Nullable [] stdin) {

    /**
     * @throws NullPointerException if the executable or the argument list is {@code null} or an argument is
     *                              {@code null}
     */
    public SpeechStart {
        Objects.requireNonNull(executable, "executable");
        arguments = List.copyOf(Objects.requireNonNull(arguments, "arguments"));
        if (arguments.stream().anyMatch(Objects::isNull)) {
            throw new NullPointerException("An argument of the speech job is never null");
        }
        if (stdin != null) {
            stdin = stdin.clone();
        }
    }

    /** @return a copy of the recording bytes; {@code null} when the job has no standard input */
    @Override
    public byte @Nullable [] stdin() {
        return stdin == null ? null : stdin.clone();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof SpeechStart(var otherExecutable, var otherArguments, var otherStdin))) {
            return false;
        }
        return Objects.equals(executable, otherExecutable) && Objects.equals(arguments, otherArguments)
                && Arrays.equals(stdin, otherStdin);
    }

    @Override
    public int hashCode() {
        return 31 * Objects.hash(executable, arguments) + Arrays.hashCode(stdin);
    }

    @Override
    public String toString() {
        return "SpeechStart[executable=%s, arguments=%s, stdin=%s]".formatted(executable, arguments,
                stdin == null ? "none" : stdin.length + " bytes");
    }
}
