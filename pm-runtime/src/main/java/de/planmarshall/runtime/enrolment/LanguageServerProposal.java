/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.enrolment;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.ProjectEnrolment.LanguageServer;
import de.planmarshall.runtime.lsp.LanguageServerRecord;
import de.planmarshall.runtime.lsp.LanguageServerRecords;

/**
 * The pure proposal of a language server's executable from the operator's login {@code PATH} (Domain Extensions §
 * Catalogues as Data, Language Servers; Job Runtime § Warm Language Server Pool, Verify-Not-Resolve Launch).
 * <p>
 * The function takes the records, the {@code language_id}s of the project's active domains and the entries of the
 * operator's login {@code PATH} as values: it reads no environment variable and starts no process. For each active
 * language id it names an active language without a record as {@link MissingRecord}, answers a record switched off as
 * {@link Disabled}, and otherwise answers the record's executable as found in the first absolute {@code PATH} entry
 * that holds an executable of that name, or the record's {@code install_hint} when it is not found. A relative
 * {@code PATH} entry is ignored rather than resolved against the daemon's working directory. The executable is a bare
 * name resolved inside its {@code PATH} entry; a path outside the entry is never returned. Symbolic links are
 * followed when the entry is checked ({@code Files.isRegularFile} follows links), and the returned path is the
 * in-entry path under the entry, not the link target. A found proposal becomes the enrolment's existing binding
 * {@link LanguageServer} with the confirmed digest and the record's arguments.
 *
 * @since 0.1
 */
@UtilityClass
public final class LanguageServerProposal {

    private static final String LANGUAGE_ID = "languageId";

    /**
     * One proposal for one active language.
     *
     * @since 0.1
     */
    public sealed interface Proposal permits Found, NotFound, Disabled, MissingRecord {

        /** @return the language id the proposal is for */
        String languageId();
    }

    /**
     * The executable was found in a {@code PATH} entry.
     *
     * @param languageId     the language id
     * @param executablePath the path inside the {@code PATH} entry
     * @param args           the record's default argument vector
     * @since 0.1
     */
    public record Found(String languageId, Path executablePath, List<String> args) implements Proposal {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Found {
            Objects.requireNonNull(languageId, LANGUAGE_ID);
            Objects.requireNonNull(executablePath, "executablePath");
            args = List.copyOf(Objects.requireNonNull(args, "args"));
        }

        /**
         * @param sha256 the confirmed SHA-256 of the executable, lowercase hex
         * @return the binding of the project's enrolment for this proposal
         */
        public LanguageServer binding(String sha256) {
            return new LanguageServer(executablePath.toString(), sha256, args);
        }
    }

    /**
     * The executable was found in no {@code PATH} entry.
     *
     * @param languageId  the language id
     * @param installHint the record's install hint
     * @since 0.1
     */
    public record NotFound(String languageId, String installHint) implements Proposal {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public NotFound {
            Objects.requireNonNull(languageId, LANGUAGE_ID);
            Objects.requireNonNull(installHint, "installHint");
        }
    }

    /**
     * The record of the language is switched off ({@code enabled: false}).
     *
     * @param languageId the language id
     * @since 0.1
     */
    public record Disabled(String languageId) implements Proposal {

        /**
         * @throws NullPointerException if the language id is {@code null}
         */
        public Disabled {
            Objects.requireNonNull(languageId, LANGUAGE_ID);
        }
    }

    /**
     * The active language id has no record in the language-server catalogue.
     *
     * @param languageId the active language id
     * @since 0.1
     */
    public record MissingRecord(String languageId) implements Proposal {

        /**
         * @throws NullPointerException if the language id is {@code null}
         */
        public MissingRecord {
            Objects.requireNonNull(languageId, LANGUAGE_ID);
        }
    }

    /**
     * @param records       the language-server records
     * @param activeLanguageIds the language ids of the project's active domains
     * @param pathEntries   the entries of the operator's login {@code PATH}, in order, as values
     * @return one proposal per active language id, in language-id order
     */
    public static List<Proposal> propose(LanguageServerRecords records, Set<String> activeLanguageIds,
            List<String> pathEntries) {
        Objects.requireNonNull(records, "records");
        Objects.requireNonNull(activeLanguageIds, "activeLanguageIds");
        Objects.requireNonNull(pathEntries, "pathEntries");
        var proposals = new ArrayList<Proposal>();
        for (var languageId : new TreeSet<>(activeLanguageIds)) {
            var languageServer = records.findIncludingDisabled(languageId);
            if (languageServer.isPresent()) {
                proposals.add(propose(languageServer.get(), pathEntries));
            } else {
                proposals.add(new MissingRecord(languageId));
            }
        }
        return List.copyOf(proposals);
    }

    /**
     * @param record     the language-server record
     * @param pathEntries the entries of the operator's login {@code PATH}
     * @return the found executable, the record's install hint or {@link Disabled} when the record is switched off
     */
    public static Proposal propose(LanguageServerRecord languageServer, List<String> pathEntries) {
        Objects.requireNonNull(languageServer, "languageServer");
        Objects.requireNonNull(pathEntries, "pathEntries");
        if (!languageServer.enabled()) {
            return new Disabled(languageServer.languageId());
        }
        return findExecutable(languageServer.executable(), pathEntries)
                .<Proposal>map(path -> new Found(languageServer.languageId(), path, languageServer.args()))
                .orElseGet(() -> new NotFound(languageServer.languageId(), languageServer.installHint()));
    }

    private static Optional<Path> findExecutable(String executable, List<String> pathEntries) {
        if (executable.isEmpty() || executable.contains("/") || executable.contains("\\")
                || ".".equals(executable) || "..".equals(executable)) {
            return Optional.empty();
        }
        for (var entry : pathEntries) {
            var found = findInEntry(entry, executable);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    private static Optional<Path> findInEntry(String entry, String executable) {
        if (entry.isEmpty()) {
            return Optional.empty();
        }
        try {
            var directory = Path.of(entry);
            if (!directory.isAbsolute()) {
                return Optional.empty();
            }
            return resolveWithin(directory.normalize(), executable);
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
    }

    /**
     * Resolves a bare executable name inside an absolute, normalized {@code PATH} entry, refusing a path that escapes
     * the entry. A symbolic link is followed by {@link Files#isRegularFile}; the path returned is the in-entry path.
     *
     * @param directory  the absolute, normalized {@code PATH} entry
     * @param executable the executable name
     * @return the in-entry executable path, or empty when it would leave the entry or is not executable
     */
    static Optional<Path> resolveWithin(Path directory, String executable) {
        try {
            var candidate = directory.resolve(executable).normalize();
            if (!candidate.startsWith(directory)) {
                return Optional.empty();
            }
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                return Optional.of(candidate);
            }
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
        return Optional.empty();
    }
}
