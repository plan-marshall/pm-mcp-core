/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.knowledge;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;


import lombok.experimental.UtilityClass;

import de.planmarshall.workflow.finalize.AdrLandingNumbers;

/**
 * Reads a project's architecture decision records from its checkout (PM-TOOL-3).
 * <p>
 * An ADR is a tracked file {@code NNN-<slug>.adoc} directly or deeper below a directory named {@code adr}; the form of
 * the file name is the one {@link AdrLandingNumbers#fileNumber(String)} states. The title is the document title, the
 * first line that begins with {@code = }, without its numbering; the status and the date are the first paragraph of
 * the sections {@code == Status} and {@code == Date}, or the value of the lines {@code Status::} and {@code Date::}.
 * <p>
 * A file is read only when it is a regular file inside the checkout, at most {@value #MAX_BYTES} bytes long, valid
 * UTF-8 and titled. Every other file is reported as {@link NotRead} with its path and reason; one such file never
 * ends the read of the others.
 *
 * @since 0.1
 */
@UtilityClass
public class AdrFiles {

    /** The longest ADR file that is read, in bytes. */
    public static final int MAX_BYTES = 262_144;

    private static final String ADR_DIRECTORY = "adr";
    /** The separator of a repository-relative path, on every platform. */
    private static final String SEPARATOR = "/";
    private static final char BYTE_ORDER_MARK = '\uFEFF';
    private static final String TITLE_PREFIX = "= ";
    private static final String SECTION_PREFIX = "==";
    private static final String SUPERSEDED_BY = "Superseded by";
    private static final Pattern NUMBERED_TITLE = Pattern.compile(
            "^(?:ADR\\s+)?(?:[a-z][a-z0-9-]*[ /])?\\d{1,3}\\s*[:\\u2014\\u2013-](.*)$");
    private static final Pattern ISO_DATE = Pattern.compile("^(\\d{4}-\\d{2}-\\d{2})(?!\\d)");
    private static final Pattern NAMED_NUMBER = Pattern.compile(
            "^`?(?:([a-z][a-z0-9-]*)[ /])?(\\d{1,3})(?![A-Za-z0-9])");
    private static final Pattern LINK_TARGET = Pattern.compile("^(?:link|xref):([^\\s\\[\\]]+)\\[");

    /**
     * Why an ADR file was not read.
     *
     * @since 0.1
     */
    public enum Reason {
        /** The path is no regular file inside the checkout: a symbolic link, a directory or a path that leaves it. */
        NOT_A_REGULAR_FILE("not_a_regular_file"),
        /** The file is longer than {@value AdrFiles#MAX_BYTES} bytes. */
        TOO_LARGE("too_large"),
        /** The file is not valid UTF-8. */
        NOT_UTF8("not_utf8"),
        /** The file has no document title. */
        NO_TITLE("no_title"),
        /** The file is missing or cannot be read. */
        UNREADABLE("unreadable");

        private final String wireName;

        Reason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the reason in an answer */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * An ADR file that was not read.
     *
     * @param path   the repository-relative path of the file
     * @param reason why it was not read
     * @since 0.1
     */
    public record NotRead(String path, Reason reason) {

        /** @throws NullPointerException if a component is {@code null} */
        public NotRead {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * What reading ADR files found.
     *
     * @param records the ADRs that were read, in the order of their paths
     * @param notRead the ADR files that were not read, in the order of their paths
     * @since 0.1
     */
    public record Reading(List<AdrRecord> records, List<NotRead> notRead) {

        /** @throws NullPointerException if a component is {@code null} */
        public Reading {
            records = List.copyOf(Objects.requireNonNull(records, "records"));
            notRead = List.copyOf(Objects.requireNonNull(notRead, "notRead"));
        }
    }

    /**
     * @param path a repository-relative path with {@code /} as its separator
     * @return whether the path names an ADR file: {@code NNN-<slug>.adoc} directly or deeper below a directory named
     *         {@code adr}, with no empty, {@code .} or {@code ..} segment
     */
    public static boolean isAdrPath(String path) {
        Objects.requireNonNull(path, "path");
        var segments = path.split(SEPARATOR, -1);
        if (AdrLandingNumbers.fileNumber(segments[segments.length - 1]).isEmpty()) {
            return false;
        }
        var belowAdr = false;
        for (var index = 0; index < segments.length - 1; index++) {
            var segment = segments[index];
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment) || segment.indexOf('\\') >= 0) {
                return false;
            }
            belowAdr = belowAdr || ADR_DIRECTORY.equals(segment);
        }
        return belowAdr;
    }

    /**
     * @param tracked the repository-relative paths of the tracked files of the checkout
     * @return the paths that name an ADR file, ordered
     */
    public static List<String> adrPaths(Collection<String> tracked) {
        Objects.requireNonNull(tracked, "tracked");
        var paths = new TreeSet<String>();
        for (var path : tracked) {
            if (isAdrPath(path)) {
                paths.add(path);
            }
        }
        return List.copyOf(paths);
    }

    /**
     * Reads every ADR among the tracked files of a checkout.
     *
     * @param checkout the root of the checkout
     * @param tracked  the repository-relative paths of the tracked files
     * @return the ADRs that were read and the files that were not
     */
    public static Reading read(Path checkout, Collection<String> tracked) {
        Objects.requireNonNull(checkout, "checkout");
        var paths = adrPaths(tracked);
        var known = Set.copyOf(paths);
        var records = new ArrayList<AdrRecord>();
        var notRead = new ArrayList<NotRead>();
        for (var path : paths) {
            var reading = readOne(checkout, path, known);
            records.addAll(reading.records());
            notRead.addAll(reading.notRead());
        }
        return new Reading(records, notRead);
    }

    /**
     * Reads one ADR file.
     *
     * @param checkout the root of the checkout
     * @param path     the repository-relative path of an ADR file ({@link #isAdrPath(String)})
     * @param adrPaths the paths of every ADR file of the checkout, against which the status is resolved
     * @return the one record that was read, or the one file that was not
     * @throws IllegalArgumentException if the path names no ADR file
     */
    public static Reading readOne(Path checkout, String path, Set<String> adrPaths) {
        return readOne(checkout, path, adrPaths, true);
    }

    /**
     * Reads one ADR file against a listing that may be incomplete: a successor named by its number alone is resolved
     * only when the listing is complete, because one visible file of that number does not show that it is the only
     * one.
     */
    static Reading readOne(Path checkout, String path, Set<String> adrPaths, boolean listingComplete) {
        Objects.requireNonNull(checkout, "checkout");
        Objects.requireNonNull(adrPaths, "adrPaths");
        if (!isAdrPath(path)) {
            throw new IllegalArgumentException("no ADR file: " + path);
        }
        var file = checkout.resolve(path);
        byte[] content;
        try {
            var attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isRegularFile() || !inside(checkout, file)) {
                return notRead(path, Reason.NOT_A_REGULAR_FILE);
            }
            if (attributes.size() > MAX_BYTES) {
                return notRead(path, Reason.TOO_LARGE);
            }
            try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                content = in.readNBytes(MAX_BYTES + 1);
            }
            // The path is checked again after the read: a directory above the file that was exchanged meanwhile
            // shows as another file or as a path out of the checkout.
            var after = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!Objects.equals(attributes.fileKey(), after.fileKey()) || !inside(checkout, file)) {
                return notRead(path, Reason.NOT_A_REGULAR_FILE);
            }
        } catch (IOException _) {
            return notRead(path, Reason.UNREADABLE);
        }
        if (content.length > MAX_BYTES) {
            return notRead(path, Reason.TOO_LARGE);
        }
        var text = decode(content);
        if (text.isEmpty()) {
            return notRead(path, Reason.NOT_UTF8);
        }
        return parse(path, text.get(), adrPaths, listingComplete).map(adr -> new Reading(List.of(adr), List.of()))
                .orElseGet(() -> notRead(path, Reason.NO_TITLE));
    }

    private static Reading notRead(String path, Reason reason) {
        return new Reading(List.of(), List.of(new NotRead(path, reason)));
    }

    private static boolean inside(Path checkout, Path file) throws IOException {
        return file.toRealPath().startsWith(checkout.toRealPath());
    }

    private static Optional<String> decode(byte[] content) {
        var decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            var text = decoder.decode(ByteBuffer.wrap(content)).toString();
            return Optional.of(!text.isEmpty() && text.charAt(0) == BYTE_ORDER_MARK ? text.substring(1) : text);
        } catch (CharacterCodingException _) {
            return Optional.empty();
        }
    }

    private static Optional<AdrRecord> parse(String path, String text, Set<String> adrPaths,
            boolean listingComplete) {
        var lines = text.lines().toList();
        var title = title(lines);
        if (title.isEmpty()) {
            return Optional.empty();
        }
        var fileName = path.substring(path.lastIndexOf(SEPARATOR) + 1);
        var number = AdrLandingNumbers.fileNumber(fileName).orElseThrow(
                () -> new IllegalArgumentException("no ADR file: " + path));
        var status = member(lines, "Status");
        var supersededBy = supersededBy(status, path, adrPaths, listingComplete);
        return Optional.of(AdrRecord.builder().identifier(identifier(path)).number(number).title(title.get())
                .status(status).date(date(member(lines, "Date")).orElse(null)).path(path).text(text)
                .supersededBy(supersededBy.orElse(null)).successorUnknown(replaced(status) && supersededBy.isEmpty())
                .build());
    }

    private static Optional<String> title(List<String> lines) {
        for (var line : lines) {
            if (line.startsWith(TITLE_PREFIX)) {
                var shared = AdrLandingNumbers.titleText(line);
                if (shared.isPresent()) {
                    return shared.map(String::strip).filter(text -> !text.isEmpty());
                }
                var heading = line.substring(TITLE_PREFIX.length()).strip();
                var numbered = NUMBERED_TITLE.matcher(heading);
                var title = numbered.matches() ? numbered.group(1).strip() : heading;
                return title.isEmpty() ? Optional.empty() : Optional.of(title);
            }
        }
        return Optional.empty();
    }

    /** The first paragraph of the section {@code == <name>}, or the value of the line {@code <name>::}. */
    private static String member(List<String> lines, String name) {
        var heading = SECTION_PREFIX + " " + name;
        var attribute = name + "::";
        for (var index = 0; index < lines.size(); index++) {
            var line = lines.get(index).strip();
            if (line.equals(heading)) {
                return paragraph(lines, index + 1);
            }
            if (line.startsWith(attribute)) {
                return line.substring(attribute.length()).strip();
            }
        }
        return "";
    }

    private static String paragraph(List<String> lines, int from) {
        var paragraph = new StringBuilder();
        for (var index = from; index < lines.size(); index++) {
            var line = lines.get(index).strip();
            if (line.startsWith(SECTION_PREFIX) || line.isEmpty() && !paragraph.isEmpty()) {
                break;
            }
            if (!line.isEmpty()) {
                paragraph.append(paragraph.isEmpty() ? "" : " ").append(line);
            }
        }
        return paragraph.toString();
    }

    private static Optional<LocalDate> date(String text) {
        var matcher = ISO_DATE.matcher(text);
        if (!matcher.find()) {
            return Optional.empty();
        }
        try {
            return Optional.of(LocalDate.parse(matcher.group(1)));
        } catch (DateTimeException _) {
            return Optional.empty();
        }
    }

    private static String identifier(String path) {
        var segments = path.split(SEPARATOR);
        var fileName = segments[segments.length - 1];
        var below = new StringBuilder();
        var adr = -1;
        for (var index = 0; index < segments.length - 1; index++) {
            if (ADR_DIRECTORY.equals(segments[index])) {
                adr = index;
            }
        }
        for (var index = adr + 1; index < segments.length - 1; index++) {
            below.append(segments[index]).append(SEPARATOR);
        }
        return below.append(fileName, 0, 3).toString();
    }

    /** Whether a status says that the record was replaced: it begins with the words {@code Superseded by}. */
    private static boolean replaced(String status) {
        return status.startsWith(SUPERSEDED_BY) && (status.length() == SUPERSEDED_BY.length()
                || !Character.isLetterOrDigit(status.codePointAt(SUPERSEDED_BY.length())));
    }

    /**
     * The ADR a status names as the one that replaced it: only a status that begins with {@code Superseded by} and
     * then names an ADR of the project, by a link or by a number of the same directory.
     */
    private static Optional<String> supersededBy(String status, String path, Set<String> adrPaths,
            boolean listingComplete) {
        if (!replaced(status)) {
            return Optional.empty();
        }
        var named = status.substring(SUPERSEDED_BY.length()).strip();
        if (named.startsWith("ADR") && named.length() > 3 && Character.isWhitespace(named.charAt(3))) {
            named = named.substring(3).strip();
        }
        var directory = path.substring(0, path.lastIndexOf(SEPARATOR));
        var link = LINK_TARGET.matcher(named);
        if (link.find()) {
            return resolve(directory, link.group(1)).filter(adrPaths::contains).filter(target -> !target.equals(path));
        }
        var number = NAMED_NUMBER.matcher(named);
        if (!listingComplete || !number.find()) {
            return Optional.empty();
        }
        var qualifier = number.group(1);
        if (qualifier != null && !qualifier.equals(directory.substring(directory.lastIndexOf(SEPARATOR) + 1))) {
            return Optional.empty();
        }
        return numbered(directory, Integer.parseInt(number.group(2)), adrPaths)
                .filter(target -> !target.equals(path));
    }

    private static Optional<String> numbered(String directory, int number, Set<String> adrPaths) {
        String found = null;
        for (var candidate : adrPaths) {
            var slash = candidate.lastIndexOf(SEPARATOR);
            if (candidate.substring(0, slash).equals(directory)
                    && AdrLandingNumbers.fileNumber(candidate.substring(slash + 1)).filter(n -> n == number)
                    .isPresent()) {
                if (found != null) {
                    return Optional.empty();
                }
                found = candidate;
            }
        }
        return Optional.ofNullable(found);
    }

    /** Resolves a link target against the directory of the file that carries it; a target that leaves the tree is none. */
    private static Optional<String> resolve(String directory, String target) {
        var fragment = target.indexOf('#');
        var relative = fragment >= 0 ? target.substring(0, fragment) : target;
        if (relative.isEmpty() || relative.contains("://") || relative.startsWith(SEPARATOR)) {
            return Optional.empty();
        }
        var segments = new ArrayDeque<String>(List.of(directory.split(SEPARATOR)));
        for (var segment : relative.split(SEPARATOR)) {
            if ("..".equals(segment)) {
                if (segments.isEmpty()) {
                    return Optional.empty();
                }
                segments.removeLast();
            } else if (!segment.isEmpty() && !".".equals(segment)) {
                segments.addLast(segment);
            }
        }
        return Optional.of(String.join(SEPARATOR, segments));
    }
}
