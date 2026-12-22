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

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.experimental.UtilityClass;

/**
 * Lists a git configuration text with git itself, so the entries the advance compares are the ones git would read
 * (ADR {@code runtime-job/027}): a comment ends at its newline, a repeated key is a repeated row in the order the file
 * declares it, and a form this runtime cannot place does not exist, because the grammar is git's and not a second
 * parser's.
 * <p>
 * The text is written to a private copy the runtime owns, with an owner-only mode where the file system has POSIX
 * permissions, and git lists that copy with {@code --no-includes}: an include is one {@code include.path} row and is
 * never followed here, so git reads no path the text names. Git runs with an environment this call builds from an
 * allowlist, so no inherited {@code GIT_*} variable, no global and no system configuration takes part; it runs no hook
 * and no pager, and its output and its run are both bounded. The row bound is applied while the rows are read, so a
 * listing never holds more rows than the bound admits. A git that cannot be started, refuses the text, overruns its bound
 * or writes more rows than the bound admits answers empty: the caller then refuses the configuration, never an empty list
 * of rows.
 *
 * @since 0.1
 */
@UtilityClass
final class GitConfigurationListing {

    /** How long git may take to list one configuration text before the listing is refused. */
    static final int LISTING_TIMEOUT_SECONDS = 5;

    /** Largest listing the reader accepts; a larger one is refused rather than read. */
    static final int MAX_LISTING_BYTES = 8 * 1024 * 1024;

    /** The program the listing runs; it is resolved to an absolute path from the absolute entries of {@code PATH}. */
    private static final String PROGRAM = "git";

    /** The prefix and suffix of the private copy the listing runs on. */
    static final String TEMPORARY_PREFIX = "pm-git-config-";
    private static final String TEMPORARY_SUFFIX = ".config";

    /** The mode of the private copy: the runtime's own user alone may read and write it. */
    private static final FileAttribute<Set<PosixFilePermission>> OWNER_ONLY_FILE =
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"));

    /**
     * One row of a configuration text, in the order git lists it.
     *
     * @param valuePresent whether git listed a value at all: a bare boolean and an explicit empty value read differently,
     *                     so the digest must keep them apart
     */
    record Row(String key, String value, boolean valuePresent) {
    }

    /**
     * Lists a configuration text as git reads it.
     *
     * @param text the bytes of one configuration file
     * @return the rows in the order git lists them; empty when git cannot list the text inside its bound
     */
    static Optional<List<Row>> of(byte[] text) {
        try {
            var copy = copy(text);
            try {
                return list(copy);
            } finally {
                delete(copy);
            }
        } catch (IOException | UnsupportedOperationException _) {
            return Optional.empty();
        }
    }

    /**
     * @return the private copy of the text, owner-only where the file system has POSIX permissions; a file system
     *         without them refuses the listing (the exception reaches {@link #of} as an empty answer), so no advance is
     *         decided on a text whose private copy could not be owner-only
     */
    static Path copy(byte[] text) throws IOException {
        var copy = Files.createTempFile(TEMPORARY_PREFIX, TEMPORARY_SUFFIX, OWNER_ONLY_FILE);
        var written = false;
        try {
            Files.write(copy, text, StandardOpenOption.TRUNCATE_EXISTING);
            written = true;
        } finally {
            if (!written) {
                // a write that fails must not leave configuration text behind; the fault still reaches the caller,
                // which answers empty either way
                delete(copy);
            }
        }
        return copy;
    }

    /** @return the rows git lists for the copy, or empty when it cannot answer inside the bound */
    private static Optional<List<Row>> list(Path copy) throws IOException {
        return list(copy, System.getenv());
    }

    /**
     * @param copy        the private copy of the text
     * @param environment the environment the child's own is built from
     * @return the rows git lists for the copy, or empty when no git resolves or it cannot answer inside the bound
     */
    static Optional<List<Row>> list(Path copy, Map<String, String> environment) throws IOException {
        var program = resolveProgram(environment);
        if (program.isEmpty()) {
            return Optional.empty();
        }
        var builder = new ProcessBuilder(program.get(), "config", "--file", copy.toString(), "--list", "--null",
                "--no-includes")
                .redirectError(ProcessBuilder.Redirect.DISCARD);
        sanitisedEnvironment(builder, environment);
        return conclude(builder.start());
    }

    /**
     * @return the rows the process wrote; empty when it wrote nothing inside the bound, did not end inside the timeout
     *         or failed, and a process that did not answer inside the timeout is killed, never left running
     */
    static Optional<List<Row>> conclude(Process process) throws IOException {
        Optional<byte[]> output;
        try (var input = process.getInputStream()) {
            output = readBounded(input);
        }
        if (output.isEmpty()) {
            process.destroyForcibly();
            return Optional.empty();
        }
        int exit;
        try {
            if (!process.waitFor(Duration.ofSeconds(LISTING_TIMEOUT_SECONDS))) {
                process.destroyForcibly();
                return Optional.empty();
            }
            exit = process.exitValue();
        } catch (InterruptedException _) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
        if (exit != 0) {
            return Optional.empty();
        }
        return rows(output.get());
    }

    /**
     * @param input the stream git writes its listing to
     * @return at most {@code MAX_LISTING_BYTES + 1} bytes, so a reader never grows with an unbounded stream
     * @throws IOException when the stream cannot be read
     */
    static byte[] readAtMost(InputStream input) throws IOException {
        return input.readNBytes(MAX_LISTING_BYTES + 1);
    }

    /**
     * @param bytes the bytes a bounded read produced
     * @return the bytes while they are inside the bound; empty when the stream wrote more than the bound admits
     */
    static Optional<byte[]> withinBound(byte[] bytes) {
        return bytes.length > MAX_LISTING_BYTES ? Optional.empty() : Optional.of(bytes);
    }

    /**
     * @param input the stream git writes its listing to
     * @return the bytes, at most {@code MAX_LISTING_BYTES + 1}; empty when it did not answer inside the bound
     */
    static Optional<byte[]> readBounded(InputStream input) {
        var reader = new FutureTask<byte[]>(() -> readAtMost(input));
        Thread.ofVirtual().start(reader);
        try {
            return withinBound(reader.get(LISTING_TIMEOUT_SECONDS, TimeUnit.SECONDS));
        } catch (TimeoutException | ExecutionException _) {
            return Optional.empty();
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    /**
     * Splits git's {@code --list --null} output into its rows: each record ends with a NUL, and git puts a newline
     * between a key and its value. A value may carry a newline of its own, so the FIRST newline of a record separates
     * the key from the value; a record without one is a key with no value, which git reads differently from an empty one.
     * The bytes are decoded strictly, so two values that differ only in a malformed byte are never merged. The row bound
     * is applied while the rows are read, so a text that lists more rows than the configuration admits is answered
     * over-bound and no bounded listing ever holds them.
     *
     * @param output the bytes git wrote
     * @return the rows, in the order git listed them; empty when the listing carries more rows than the row bound
     * @throws CharacterCodingException when the listing is not valid UTF-8, so the caller refuses it rather than
     *                                  accepting two distinct values as one
     */
    private static Optional<List<Row>> rows(byte[] output) throws CharacterCodingException {
        var text = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(output)).toString();
        var rows = new ArrayList<Row>();
        var start = 0;
        while (start < text.length()) {
            var end = text.indexOf('\0', start);
            if (end < 0) {
                end = text.length();
            }
            var row = text.substring(start, end);
            var separator = row.indexOf('\n');
            var key = separator < 0 ? row : row.substring(0, separator);
            var value = separator < 0 ? "" : row.substring(separator + 1);
            if (!key.isEmpty()) {
                if (rows.size() >= GitMetadataDigest.MAX_ENTRIES) {
                    return Optional.empty();
                }
                rows.add(new Row(key, value, separator >= 0));
            }
            start = end + 1;
        }
        return Optional.of(List.copyOf(rows));
    }

    /**
     * Resolves the host's git from the absolute entries of {@code PATH} only: a relative or empty entry is ignored, so
     * the process's working directory cannot shadow the program. The runtime's job verification resolves a host tool by
     * the enrolment's absolute path and digest; this listing has no enrolment at the guard's seam, so it takes the
     * absolute path and runs git read-only (ADR {@code runtime-job/027} records the exception).
     *
     * @param environment the environment whose {@code PATH} is scanned
     * @return the absolute program path, or empty when no absolute entry holds an executable git, or a malformed entry
     *         reached before a match makes the search path untrustworthy (fail-closed)
     */
    // java:S135 does not apply: one flat scan of the search path, an empty or relative entry skipping it
    @SuppressWarnings("java:S135")
    static Optional<String> resolveProgram(Map<String, String> environment) {
        var path = environment.get("PATH");
        if (path == null) {
            return Optional.empty();
        }
        for (var entry : path.split(File.pathSeparator)) {
            if (entry.isEmpty()) {
                continue;
            }
            Path directory;
            try {
                directory = Path.of(entry);
            } catch (InvalidPathException _) {
                // A PATH entry the JVM cannot parse before a match is an environment the resolver cannot trust: fail
                // closed instead of skipping the entry and running a later one.
                return Optional.empty();
            }
            if (!directory.isAbsolute()) {
                continue;
            }
            var candidate = directory.resolve(PROGRAM);
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                return Optional.of(candidate.toString());
            }
        }
        return Optional.empty();
    }

    /**
     * Builds the child environment from an allowlist: nothing the parent holds is inherited except the search path git
     * needs and the Windows system directories, so an inherited {@code GIT_CONFIG_COUNT}, {@code GIT_CONFIG_PARAMETERS}
     * or another {@code GIT_*} variable cannot redirect or reconfigure the listing. A global and a system configuration
     * are switched off and a pager is disabled.
     *
     * @param builder     the process builder whose environment is replaced
     * @param parent      the environment the child's own is built from
     */
    static void sanitisedEnvironment(ProcessBuilder builder, Map<String, String> parent) {
        var environment = builder.environment();
        environment.clear();
        copyIfPresent(parent, environment, "PATH");
        copyIfPresent(parent, environment, "SYSTEMROOT");
        copyIfPresent(parent, environment, "WINDIR");
        environment.put("GIT_CONFIG_GLOBAL", "");
        environment.put("GIT_CONFIG_SYSTEM", "");
        environment.put("GIT_CONFIG_NOSYSTEM", "1");
        environment.put("GIT_OPTIONAL_LOCKS", "0");
        environment.put("GIT_TERMINAL_PROMPT", "0");
        environment.put("GIT_PAGER", "cat");
        environment.put("PAGER", "cat");
    }

    private static void copyIfPresent(Map<String, String> parent, Map<String, String> child, String name) {
        var value = parent.get(name);
        if (value != null) {
            child.put(name, value);
        }
    }

    /** Removes the private copy of a listing; a leftover is removed by the operating system's temporary directory. */
    static void delete(Path copy) {
        try {
            Files.deleteIfExists(copy);
        } catch (IOException _) {
            // the listing is over; a leftover private copy is removed by the operating system's temporary directory
        }
    }
}
