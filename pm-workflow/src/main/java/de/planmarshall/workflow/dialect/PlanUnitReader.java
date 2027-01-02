/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dialect;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;


import lombok.experimental.UtilityClass;

import de.cuioss.workflow.dsl.ParseRules;
import de.cuioss.workflow.dsl.Parsed;
import de.cuioss.workflow.dsl.UnitParser;
import de.cuioss.workflow.dsl.UnitPrinter;
import de.cuioss.workflow.spi.Dialect;
import de.cuioss.workflow.spi.Finding;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.dsl.Diagnostic;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.RefusalRule;
import de.planmarshall.workflow.dsl.UnitFrontmatterReader;

/**
 * Reads a workflow unit with the shared core and the plan dialect and hands back what the parser of the product
 * hands back: the tree of the unit or the first refusal (PM-IMPL-5).
 * <ol>
 * <li>The frontmatter is decided by {@link UnitFrontmatterReader}, the one owner of its field rules; the tree takes
 * the typed frontmatter from it.</li>
 * <li>The core reads the text with the dialect. Of its findings the first in the text is the refusal, named
 * outwards by the refusal rule of the product ({@link PlanRules}); a clause above the scope clause is the missing
 * scope of the product.</li>
 * <li>The projection turns the unit of the core into the tree and decides what the core leaves to the dialect.</li>
 * </ol>
 * No caller of the product uses this reader yet; the parser of the product stays in force beside it.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanUnitReader {

    private static final Dialect<Object, Object> DIALECT = PlanDialect.create();

    private static final Comparator<Finding> IN_TEXT_ORDER = Comparator.comparingInt(Finding::line)
            .thenComparingInt(Finding::column);

    /**
     * Reads a unit.
     *
     * @param resourceName the name of the unit text, as a diagnostic names it
     * @param source       the text of the unit
     * @param origin       whether the unit is a default or a project unit
     * @return the tree of the unit, or the first refusal
     */
    public static ParseResult read(String resourceName, String source, UnitOrigin origin) {
        return read(resourceName, source, origin, DIALECT);
    }

    static ParseResult read(String resourceName, String source, UnitOrigin origin, Dialect<?, ?> dialect) {
        var frontmatter = UnitFrontmatterReader.read(resourceName, source);
        if (frontmatter instanceof UnitFrontmatterReader.Result.Refused(var diagnostic)) {
            return new ParseResult.Refused(diagnostic);
        }
        return switch (UnitParser.parse(resourceName, source, dialect)) {
            case Parsed.Refused(var findings) -> new ParseResult.Refused(diagnostic(resourceName, source, findings));
            case Parsed.Ready ready -> {
                try {
                    yield new ParseResult.Parsed(Projection.project(ready.unit(), source,
                            ((UnitFrontmatterReader.Result.Read) frontmatter).frontmatter(), origin));
                } catch (Refusal refusal) {
                    yield new ParseResult.Refused(new Diagnostic(refusal.rule(), resourceName, refusal.line(),
                            refusal.column(), refusal.getMessage()));
                }
            }
        };
    }

    /**
     * Prints a unit in the canonical order of the product, with the printer of the core and the plan dialect.
     *
     * @param resourceName the name of the unit text
     * @param source       the text of the unit
     * @return the printed text, or empty when the core refuses the text
     */
    public static Optional<String> print(String resourceName, String source) {
        return UnitParser.parse(resourceName, source, DIALECT) instanceof Parsed.Ready ready
                ? Optional.of(UnitPrinter.print(Canonical.of(ready.unit()), DIALECT))
                : Optional.empty();
    }

    /**
     * Names the rule behind the refusal of a text: the rule id of the core for a text the core refuses, and the rule
     * id of the dialect for a text the core reads and the dialect refuses. For a unit of an older or a newer format it
     * names {@value PlanRules#FORMAT_OUTDATED} or {@value PlanRules#FORMAT_NEWER}, which
     * {@link PlanRules#refusalRule(String)} does not map to a refusal rule.
     *
     * @param resourceName the name of the unit text
     * @param source       the text of the unit
     * @param origin       whether the unit is a default or a project unit
     * @return the rule id, or empty when the text is read
     */
    public static Optional<String> refusingRule(String resourceName, String source, UnitOrigin origin) {
        if (UnitParser.parse(resourceName, source, DIALECT) instanceof Parsed.Refused(var findings)) {
            return findings.stream().min(IN_TEXT_ORDER).map(Finding::rule);
        }
        return read(resourceName, source, origin) instanceof ParseResult.Refused(var diagnostic)
                ? Optional.of(PlanRules.of(diagnostic.rule()))
                : Optional.empty();
    }

    private static Diagnostic diagnostic(String resourceName, String source, List<Finding> findings) {
        var first = findings.stream().min(IN_TEXT_ORDER).orElseThrow();
        var rule = PlanRules.refusalRule(first.rule()).orElse(RefusalRule.STRUCTURE);
        if (ParseRules.CLAUSE_PLACE.equals(first.rule()) && first.line() > headerLine(source)
                && first.line() < scopeLine(source)) {
            rule = RefusalRule.MISSING_SCOPE;
        }
        if (first.rule().equals(PlanRules.of(RefusalRule.INSTANCE_HEADER)) && instanceLines(source, first.line()) > 1) {
            return new Diagnostic(RefusalRule.MISSING_SCOPE, resourceName, first.line(), 1,
                    "the unit declares no scope clause; found 'instance'");
        }
        return new Diagnostic(rule, resourceName, first.line(), first.column(), first.message());
    }

    /** Counts the instance lines of a text down to a line: the product admits one, and refuses the next unread. */
    private static long instanceLines(String source, int last) {
        return source.lines().limit(last).filter(line -> startsWithWord(line, "instance")).count();
    }

    /** The line of the scope clause, or a line past every line of a text that has none. */
    private static int scopeLine(String source) {
        return lineOf(source, "scope");
    }

    /** The header line of the unit, on which a clause out of place is a line written wrong and no missing scope. */
    private static int headerLine(String source) {
        return lineOf(source, "workflow");
    }

    private static int lineOf(String source, String word) {
        var lines = source.split("\n", -1);
        for (var number = 1; number <= lines.length; number++) {
            if (startsWithWord(lines[number - 1], word)) {
                return number;
            }
        }
        return Integer.MAX_VALUE;
    }

    /** Whether a line starts with a word, after blanks and before a blank or its end, as both lexers read it. */
    static boolean startsWithWord(String line, String word) {
        var stripped = line.stripLeading();
        return stripped.startsWith(word)
                && (stripped.length() == word.length() || Character.isWhitespace(stripped.charAt(word.length())));
    }
}
