/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.lsp;

import java.util.List;
import java.util.Objects;
import lombok.Builder;

/**
 * One validated language-server record of the language-server catalogue, {@code language-server-v1} (Domain Extensions
 * § Catalogues as Data, Language Servers).
 * <p>
 * The record names the language id, the executable the enrolment looks for in the operator's login {@code PATH}, its
 * default argument vector, the install hint shown when the executable is not found, the file globs it serves and the
 * reserved {@code enabled} switch. A record alone starts nothing; the operator's confirmation writes the binding into
 * the project's enrolment. The verification of that binding before every launch is owed to the assembly until it lands;
 * this module's {@code LspClient} starts the command it is given.
 *
 * @param languageId   the key; the language id of the LSP pool's instances and of {@code pm_lsp}
 * @param executable   the executable name looked for in the login {@code PATH}
 * @param args         the default argument vector
 * @param installHint  the text shown when the executable is not found
 * @param fileGlobs    the files the server serves
 * @param enabled      the reserved catalogue switch
 * @since 0.1
 */
@Builder
public record LanguageServerRecord(String languageId, String executable, List<String> args, String installHint,
List<String> fileGlobs, boolean enabled) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public LanguageServerRecord {
        Objects.requireNonNull(languageId, "languageId");
        Objects.requireNonNull(executable, "executable");
        args = List.copyOf(Objects.requireNonNull(args, "args"));
        Objects.requireNonNull(installHint, "installHint");
        fileGlobs = List.copyOf(Objects.requireNonNull(fileGlobs, "fileGlobs"));
    }
}
