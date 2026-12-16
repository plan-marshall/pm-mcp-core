/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.corpus.sources.log;

import de.cuioss.tools.logging.LogRecord;
import de.cuioss.tools.logging.LogRecordModel;
import lombok.experimental.UtilityClass;

/**
 * Log messages of the module {@code pm-corpus-sources}, the import of the public sources of the verification corpus
 * that only the local verification of the project's own development runs.
 * <p>
 * Identifier ranges: INFO 001-099, WARN 100-199, ERROR 200-299. A new message takes the next free identifier of
 * its level.
 *
 * @since 0.1
 */
@UtilityClass
public final class CorpusSourcesLogMessages {

    /** Prefix of all log messages of {@code pm-corpus-sources}. */
    public static final String PREFIX = "PM_CORPUS_SOURCES";

    /** INFO level messages. */
    @UtilityClass
    public static final class INFO {

        /**
         * Logged when the import of the corpus sources covers a source: every file matched its pinned hash and the
         * source's items are written below the cache root; names the source and the number of its items.
         * <p>
         * The component is {@code CorpusImport}.
         */
        public static final LogRecord CORPUS_SOURCE_IMPORTED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(1)
                .template("Corpus source '%s' imported with %s items")
                .build();
    }

    /** WARN level messages. */
    @UtilityClass
    public static final class WARN {

        /**
         * Logged when the import of the corpus sources misses a source: a fetch step did not answer
         * ({@code unreachable}), the pinned commit, a file or an LFS object is absent ({@code pin_missing}), or the
         * manifest, the overlay or the source file does not yield the selected items ({@code malformed}); names the
         * source and the reason with its detail, never a credential. None of the source's items is written and the
         * other sources are imported; a source missed as {@code unreachable} or {@code pin_missing} makes the import's
         * verdict {@code PARTIAL}, one missed as {@code malformed} makes it {@code FAILED}, which fails the local
         * verification. A hash mismatch, which also misses the source and fails the import, is logged as
         * {@code PM_CORPUS_SOURCES-200} instead.
         * <p>
         * The component is {@code CorpusImport}.
         */
        public static final LogRecord CORPUS_SOURCE_MISSED = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(100)
                .template("Corpus source '%s' missed, its items are left out: %s")
                .build();

        /**
         * Logged when the Git LFS object of a corpus source is not downloaded: the endpoint did not answer, timed out
         * or answered an error status, refused the object in its batch answer, or does not have it; names the oid, the
         * repository without user information and the detail, never a credential, a header value of the download
         * action or the query of a download URL. Bytes the endpoint delivers are not logged here; the import checks
         * them against the pinned SHA-256 ({@code PM_CORPUS_SOURCES-200}).
         * <p>
         * The component is {@code LfsBatchClient}.
         */
        public static final LogRecord CORPUS_LFS_OBJECT_UNAVAILABLE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(101)
                .template("LFS object '%s' of '%s' not downloaded: %s")
                .build();

        /**
         * Logged when a step of the HTTPS fetch of a corpus source does not fetch: the dataset API did not answer,
         * timed out or answered an error status, the pinned commit or the file is absent at the pin, or the request
         * was refused; names the repository without user information, query or fragment, and the detail. A repository
         * URL without scheme or host is named {@code <a URL without scheme or host>} and none of its parts is logged,
         * so writing the WARN never fails on what the caller handed in. Bytes the raw endpoint delivers are not logged
         * here; the import checks them against the pinned SHA-256.
         * <p>
         * The component is {@code HuggingFaceSourceRepository}.
         */
        public static final LogRecord CORPUS_HTTPS_SOURCE_UNAVAILABLE = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(102)
                .template("HTTPS source '%s' not fetched: %s")
                .build();
    }

    /** ERROR level messages. */
    @UtilityClass
    public static final class ERROR {

        /**
         * Logged when a file of a corpus source, its LFS pointer oid or the LFS object delivered for it does not have
         * the SHA-256 its manifest pins; names the source, the file, the expected hash and what was found. The source
         * is missed ({@code hash_mismatch}): none of its items is written, and the import's verdict is
         * {@code FAILED}, which fails the local verification.
         * <p>
         * The component is {@code CorpusImport}.
         */
        public static final LogRecord CORPUS_SOURCE_HASH_MISMATCH = LogRecordModel.builder()
                .prefix(PREFIX)
                .identifier(200)
                .template("Corpus source '%s' fails its hash: file '%s' expected %s, found %s")
                .build();
    }
}
