/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * The tier-0 file inventory of the working tree (Domain Extensions § Architecture Query Resources,
 * {@code pm://architecture/files}): the file categories (content classes and file types) with their counts, and the
 * coverage block {@code {files_scanned, excluded{reason: n}, complete}}.
 * <p>
 * A zero count is honest only when {@code files_scanned > 0} and {@code complete: true}; otherwise the category renders
 * {@link Count.Indeterminate}, never {@code 0}. The content classes are the fixed set of {@link #CONTENT_CLASSES}, so a
 * category with no file in a non-empty complete listing answers a measured zero; the file types are the observed
 * extensions.
 *
 * @param contentClasses the counts per content class
 * @param fileTypes      the counts per observed file type
 * @param coverage       the coverage of the listing
 * @since 0.1
 */
public record FileInventory(Map<String, Count> contentClasses, Map<String, Count> fileTypes, Coverage coverage) {

    /** The fixed content classes the inventory reports, in order. */
    public static final List<String> CONTENT_CLASSES = List.of("code", "configuration", "documentation", "other");

    private static final Set<String> DOCUMENTATION_EXTENSIONS = Set.of("md", "adoc", "txt", "rst");

    private static final Set<String> CODE_EXTENSIONS = Set.of("java", "kt", "kts", "py", "js", "jsx", "ts", "tsx", "go",
            "rs", "c", "h", "cc", "cpp", "hpp", "cs", "rb", "php", "sh", "bash", "zsh", "swift");

    private static final Set<String> CONFIGURATION_EXTENSIONS = Set.of("json", "yaml", "yml", "toml", "xml", "properties",
            "gradle", "cfg", "ini");

    private static final String NO_EXTENSION = "(no extension)";

    /**
     * The count of one category: a measured count or the explicit {@code indeterminate} answer.
     *
     * @since 0.1
     */
    public sealed interface Count permits Count.Measured, Count.Indeterminate {

        /**
         * A measured category count.
         *
         * @param value the count
         * @since 0.1
         */
        record Measured(long value) implements Count {

            /**
             * @throws IllegalArgumentException if the count is negative
             */
            public Measured {
                if (value < 0) {
                    throw new IllegalArgumentException("A category count is not negative: " + value);
                }
            }
        }

        /**
         * The category cannot be counted honestly because the population was empty or not examined completely.
         *
         * @since 0.1
         */
        record Indeterminate() implements Count {
        }

        /**
         * @return the rendered count: the figure, or {@code indeterminate}
         */
        default String render() {
            return switch (this) {
                case Measured(var value) -> Long.toString(value);
                case Indeterminate() -> "indeterminate";
            };
        }
    }

    /**
     * The coverage block of the inventory.
     *
     * @param filesScanned the number of tracked files the listing examined
     * @param excluded     the excluded path counts per measured reason; an unmeasured reason is absent, never a zero
     * @param complete     whether the listing examined the whole working tree
     * @since 0.1
     */
    public record Coverage(int filesScanned, Map<String, Integer> excluded, boolean complete) {

        /**
         * @throws NullPointerException     if the excluded map is {@code null}
         * @throws IllegalArgumentException if the scanned count is negative or a reason count is negative
         */
        public Coverage {
            if (filesScanned < 0) {
                throw new IllegalArgumentException("A scanned file count is not negative: " + filesScanned);
            }
            var confirmed = new TreeMap<String, Integer>();
            Objects.requireNonNull(excluded, "excluded").forEach((reason, count) -> {
                Objects.requireNonNull(reason, "exclusion reason");
                if (count == null || count < 0) {
                    throw new IllegalArgumentException("An exclusion count is not negative: " + reason);
                }
                confirmed.put(reason, count);
            });
            excluded = Collections.unmodifiableSortedMap(confirmed);
        }

        /**
         * @return whether a zero category count is an honest measured zero
         */
        public boolean zeroCountIsHonest() {
            return filesScanned > 0 && complete;
        }
    }

    /**
     * @throws NullPointerException if a member is {@code null}
     */
    public FileInventory {
        contentClasses = copy(contentClasses);
        fileTypes = copy(fileTypes);
        Objects.requireNonNull(coverage, "coverage");
    }

    /**
     * Classifies one complete listing.
     *
     * @param source the tracked and ignored paths of the working tree
     * @return the inventory of that listing
     */
    public static FileInventory of(FileInventorySource source) {
        Objects.requireNonNull(source, "source");
        var contentCounts = new LinkedHashMap<String, Long>();
        CONTENT_CLASSES.forEach(contentClass -> contentCounts.put(contentClass, 0L));
        var typeCounts = new TreeMap<String, Long>();
        for (var path : source.tracked()) {
            var type = fileType(path);
            contentCounts.merge(contentClass(type), 1L, Long::sum);
            typeCounts.merge(type, 1L, Long::sum);
        }
        var excluded = new LinkedHashMap<String, Integer>();
        excluded.put("git-ignored", source.ignored().size());
        putMeasured(excluded, "binary", source.binaryExcluded());
        putMeasured(excluded, "size-capped", source.sizeCappedExcluded());
        putMeasured(excluded, "unreadable", source.unreadableExcluded());
        var coverage = new Coverage(source.tracked().size(), excluded, source.complete());
        var contentClasses = new LinkedHashMap<String, Count>();
        contentCounts.forEach((contentClass, count) -> contentClasses.put(contentClass, countOf(count, coverage)));
        var fileTypes = new LinkedHashMap<String, Count>();
        typeCounts.forEach((type, count) -> fileTypes.put(type, countOf(count, coverage)));
        return new FileInventory(contentClasses, fileTypes, coverage);
    }

    private static void putMeasured(Map<String, Integer> excluded, String reason, @Nullable Integer count) {
        if (count != null) {
            excluded.put(reason, count);
        }
    }

    private static Count countOf(long count, Coverage coverage) {
        if (count == 0 && !coverage.zeroCountIsHonest()) {
            return new Count.Indeterminate();
        }
        return new Count.Measured(count);
    }

    private static String fileType(String path) {
        var name = path.substring(path.lastIndexOf('/') + 1);
        var dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) {
            return NO_EXTENSION;
        }
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String contentClass(String type) {
        if ("config".equals(type) || CONFIGURATION_EXTENSIONS.contains(type) || "pom".equals(type)) {
            return "configuration";
        }
        if (DOCUMENTATION_EXTENSIONS.contains(type)) {
            return "documentation";
        }
        if (CODE_EXTENSIONS.contains(type)) {
            return "code";
        }
        return "other";
    }

    private static Map<String, Count> copy(Map<String, Count> counts) {
        var confirmed = new LinkedHashMap<String, Count>();
        Objects.requireNonNull(counts, "counts").forEach((category, count) -> confirmed.put(
                Objects.requireNonNull(category, "category"), Objects.requireNonNull(count, "count")));
        return Collections.unmodifiableMap(confirmed);
    }
}
