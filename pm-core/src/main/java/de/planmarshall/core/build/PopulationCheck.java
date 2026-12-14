/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;

/**
 * The examined-population check of a gate: the modules a build log says it compiled and tested must cover every module
 * the plan's realized footprint maps to (Job Runtime § Gate Honesty Verification, item 1).
 * <p>
 * The check is pure: the mapping from the footprint to modules arrives as an input value (the caller computes it through
 * the module roots and the build map), so nothing here reads a worktree, a store or a process. The three verdicts are
 * kept apart because their remedies differ: {@link Verdict#PASS} certifies the population, {@link
 * Verdict#MISSING_MODULES} names the footprint modules the log never examined — which a wider or corrected run fixes —
 * and {@link Verdict#UNKNOWN} records that the log named no module at all, so the run certifies nothing and a clean exit
 * is no evidence of coverage.
 *
 * @since 0.1
 */
@UtilityClass
public class PopulationCheck {

    /**
     * The verdict of one examined-population check.
     *
     * @since 0.1
     */
    public enum Verdict {

        /** Every footprint module is present in the examined population. */
        PASS,

        /** The log examined at least one module, but not every footprint module; {@link Result#missingModules()} names them. */
        MISSING_MODULES,

        /** The log named no module, so the population is unknown and the run certifies nothing. */
        UNKNOWN
    }

    /**
     * The result of one check.
     *
     * @param verdict        the verdict, never null
     * @param missingModules the footprint modules the population does not cover, in the input's canonical order;
     *                       non-empty exactly for {@link Verdict#MISSING_MODULES}
     * @param examined       the population the check read, never null
     * @since 0.1
     */
    public record Result(Verdict verdict, List<String> missingModules, ExaminedPopulation examined) {

        /**
         * Validates the result and freezes the missing modules.
         *
         * @throws IllegalArgumentException if the missing modules do not fit the verdict, one of them is blank, or the
         *                                  verdict contradicts the population it names as examined
         * @throws NullPointerException     if the verdict, the population or the missing modules are null
         */
        public Result {
            Objects.requireNonNull(verdict, "verdict");
            Objects.requireNonNull(examined, "examined");
            missingModules = List.copyOf(Objects.requireNonNull(missingModules, "missingModules"));
            if ((verdict == Verdict.MISSING_MODULES) != !missingModules.isEmpty()) {
                throw new IllegalArgumentException(
                        "only a missing-modules verdict names the modules: " + verdict + " " + missingModules);
            }
            boolean unknown = examined instanceof ExaminedPopulation.Unknown;
            if ((verdict == Verdict.UNKNOWN) != unknown) {
                throw new IllegalArgumentException(
                        "only an unknown population carries the unknown verdict: " + verdict + " " + examined);
            }
            for (String module : missingModules) {
                if (module == null || module.isBlank()) {
                    throw new IllegalArgumentException("a missing module label must not be blank");
                }
            }
        }

        /**
         * @return whether the run examined every footprint module
         */
        public boolean passed() {
            return verdict == Verdict.PASS;
        }
    }

    /** Matches Windows drive-letter prefixes such as {@code C:}, {@code C:\repo}, or {@code C:/repo}. */
    private static final Pattern WINDOWS_DRIVE_PREFIX = Pattern.compile("^[A-Za-z]:(?:$|[/\\\\]).*");

    /**
     * Checks the examined population against the modules the plan's realized footprint maps to using identity label
     * matching (empty parser-label mapping).
     *
     * @param examined         the population the parser read from the log
     * @param footprintModules the modules the plan's realized footprint maps to, computed by the caller
     * @return the verdict; {@link Verdict#MISSING_MODULES} names every footprint module the population does not cover, and
     *         {@link Verdict#PASS} is returned when the population is {@link ExaminedPopulation.Measured} and the
     *         footprint is empty
     * @throws IllegalArgumentException if a footprint module label is blank or unmatchable (for example {@code .},
     *                                  {@code ..}, an absolute path starting with {@code /}, or a Windows path)
     */
    public static Result evaluate(ExaminedPopulation examined, Collection<String> footprintModules) {
        return evaluate(examined, footprintModules, Map.of());
    }

    /**
     * Checks the examined population against the footprint modules using a caller-supplied parser-label mapping.
     * <p>
     * Each parser family emits its own vocabulary — Maven project name, Gradle project path (single or colon-joined
     * such as {@code a:core}), Jest and pytest first path segment — which the caller maps to canonical footprint
     * modules through {@code parserLabelToFootprintModule}. Footprint labels are trimmed symmetrically with {@link
     * ExaminedPopulation.Measured}. Unmatchable path artifacts ({@code .}, {@code ..}, leading {@code /}, backslashes, or
     * Windows drive prefixes) are refused in both footprint modules and mapping entries and never satisfy a footprint
     * module when emitted in {@code examined} (fail closed). An empty footprint with a {@link
     * ExaminedPopulation.Measured} population answers {@link Verdict#PASS}; with {@link ExaminedPopulation.Unknown}, any
     * footprint answers {@link Verdict#UNKNOWN}.
     *
     * @param examined                     the population the parser read from the log
     * @param footprintModules             the modules the plan's realized footprint maps to, computed by the caller
     * @param parserLabelToFootprintModule caller-supplied map from parser label to footprint module name
     * @return the verdict; {@link Verdict#MISSING_MODULES} names every uncovered footprint module
     * @throws IllegalArgumentException if any footprint module or mapping entry is blank or unmatchable
     * @throws NullPointerException     if any argument or collection/map element is null
     */
    public static Result evaluate(ExaminedPopulation examined, Collection<String> footprintModules,
            Map<String, String> parserLabelToFootprintModule) {
        Objects.requireNonNull(examined, "examined");
        Objects.requireNonNull(footprintModules, "footprintModules");
        Objects.requireNonNull(parserLabelToFootprintModule, "parserLabelToFootprintModule");
        var footprint = new TreeSet<String>();
        for (String module : footprintModules) {
            footprint.add(validatedLabel(module, "footprint"));
        }
        var labelMapping = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> entry : parserLabelToFootprintModule.entrySet()) {
            String parserLabel = validatedLabel(entry.getKey(), "mapping key");
            String footprintTarget = validatedLabel(entry.getValue(), "mapping target");
            labelMapping.put(parserLabel, footprintTarget);
        }
        if (!(examined instanceof ExaminedPopulation.Measured measured)) {
            return new Result(Verdict.UNKNOWN, List.of(), examined);
        }
        var mappedExamined = new LinkedHashSet<String>();
        for (String rawLabel : measured.modules()) {
            if (!isMatchableLabel(rawLabel)) {
                continue;
            }
            mappedExamined.add(labelMapping.getOrDefault(rawLabel, rawLabel));
        }
        footprint.removeIf(mappedExamined::contains);
        return footprint.isEmpty()
                ? new Result(Verdict.PASS, List.of(), examined)
                : new Result(Verdict.MISSING_MODULES, List.copyOf(footprint), examined);
    }

    private static String validatedLabel(String label, String role) {
        Objects.requireNonNull(label, role);
        if (label.isBlank()) {
            throw new IllegalArgumentException("a " + role + " module label must not be blank");
        }
        String trimmed = label.strip();
        if (!isMatchableLabel(trimmed)) {
            throw new IllegalArgumentException("unmatchable " + role + " module label: " + trimmed);
        }
        return trimmed;
    }

    private static boolean isMatchableLabel(String label) {
        if (label.isBlank() || ".".equals(label) || "..".equals(label) || label.startsWith("/")
                || label.indexOf('\\') >= 0 || WINDOWS_DRIVE_PREFIX.matcher(label).matches()) {
            return false;
        }
        for (String segment : label.split("/", -1)) {
            if (".".equals(segment) || "..".equals(segment)) {
                return false;
            }
        }
        return true;
    }
}
