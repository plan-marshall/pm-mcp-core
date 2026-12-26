/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.FixAttribution.Attribution;

/**
 * The located-finding grounding check at filing (Store Schemas § Located Finding Grounding): a finding a model files
 * ({@code self_review}, {@code security_audit}, {@code code_review}, {@code qgate}) with a {@code file_path} is refused
 * with {@code invalid_link_args} naming the finding and the cause when the file does not exist at its
 * {@code raised_at_head} or its {@code line} lies beyond the file's last line there; a {@code security.ingress} is
 * checked the same way. A finding without {@code file_path} is not checked.
 * <p>
 * The file is read through the {@link CommitFileReader} port at the commit the finding was raised at, never from the
 * working tree. Lines are counted by the LF line endings of the raw bytes (CRLF counts as one ending because it ends in
 * LF): a file ending with a newline has as many lines as it has endings, and a file without a final newline still has
 * its last line. A refusal files nothing; the caller records it as the submission's {@code invalid_link_args}.
 * <p>
 * A finding that grounds is compared with the plan's remediation fixes ({@link FixAttribution}), whatever its source.
 * The answer carries the finding as it is to be filed, with the server's {@code introduced_by} in place of any the
 * submission held.
 *
 * @since 0.1
 */
@UtilityClass
public class FindingGrounding {

    /** The refusal code of a finding whose location does not ground at its raised head. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    private static final Set<FindingSourceKind> MODEL_SOURCES = EnumSet.of(FindingSourceKind.SELF_REVIEW,
            FindingSourceKind.SECURITY_AUDIT, FindingSourceKind.CODE_REVIEW, FindingSourceKind.QGATE);

    /** The outcome of grounding one finding. */
    public sealed interface Outcome permits Accepted, Refused {
    }

    /**
     * The finding's locations ground at its raised head (or it has no location to check).
     *
     * @param finding     the finding to file, with the {@code introduced_by} of its attribution
     * @param attribution what the comparison with the plan's fixes gave; an {@link FixAttribution.Unread} is filed
     *                    without an {@code introduced_by} and is the caller's to report
     */
    public record Accepted(Finding finding, Attribution attribution) implements Outcome {

        /** @throws NullPointerException if a component is {@code null} */
        public Accepted {
            Objects.requireNonNull(finding, "finding");
            Objects.requireNonNull(attribution, "attribution");
        }
    }

    /**
     * The finding's location does not ground at its raised head; the detail names the finding and the cause.
     *
     * @param detail the cause, naming the finding
     */
    public record Refused(String detail) implements Outcome {

        /**
         * @throws NullPointerException if the detail is {@code null}
         */
        public Refused {
            Objects.requireNonNull(detail, "detail");
        }

        /** @return the refusal code, always {@value #INVALID_LINK_ARGS} */
        public String code() {
            return INVALID_LINK_ARGS;
        }
    }

    /**
     * Checks a finding's location at its {@code raised_at_head} and attributes the finding to the fix whose lines it
     * stands on.
     *
     * @param finding the finding to file
     * @param reader  the port reading a file at a commit
     * @param fixes   the remediation fix commits of the finding's plan
     * @param git     the port the lines of the fixes are read through
     * @return accepted with the finding to file, or refused with the finding and cause named
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Outcome check(Finding finding, CommitFileReader reader, RemediationFixes fixes, FixDiffReader git) {
        Objects.requireNonNull(finding, "finding");
        Objects.requireNonNull(reader, "reader");
        Objects.requireNonNull(fixes, "fixes");
        Objects.requireNonNull(git, "git");
        if (MODEL_SOURCES.contains(finding.source()) && finding.filePath() != null) {
            var refusal = checkLocation(finding, finding.filePath(), finding.line(), "file_path", reader);
            if (refusal.isPresent()) {
                return new Refused(refusal.get());
            }
        }
        if (finding.security() != null) {
            var ingress = finding.security().ingress();
            var refusal = checkLocation(finding, ingress.filePath(), ingress.line(), "security.ingress", reader);
            if (refusal.isPresent()) {
                return new Refused(refusal.get());
            }
        }
        var attribution = FixAttribution.attribute(finding, fixes, git);
        return new Accepted(finding.toBuilder().introducedBy(attribution.introducedBy().orElse(null)).build(),
                attribution);
    }

    private static Optional<String> checkLocation(Finding finding, String path, @Nullable Integer line, String member,
            CommitFileReader reader) {
        var sha = finding.raisedAtHead();
        var content = reader.readAtCommit(Objects.requireNonNull(sha, "raised_at_head"), path);
        if (content.isEmpty()) {
            return Optional.of("finding %s: %s '%s' does not exist at raised_at_head %s"
                    .formatted(finding.findingId(), member, path, sha));
        }
        if (line != null) {
            var lines = countLines(content.get());
            if (line > lines) {
                return Optional.of("finding %s: %s line %d lies beyond the last line %d of '%s' at raised_at_head %s"
                        .formatted(finding.findingId(), member, line, lines, path, sha));
            }
        }
        return Optional.empty();
    }

    /**
     * @param content the raw bytes of a file
     * @return the number of lines; an empty file has none, a file ending with LF has as many as its LF bytes, and a
     *         file without a final LF counts its last unterminated line as well
     */
    static int countLines(byte[] content) {
        var lines = 0;
        for (var value : content) {
            if (value == '\n') {
                lines++;
            }
        }
        return content.length > 0 && content[content.length - 1] != '\n' ? lines + 1 : lines;
    }
}
