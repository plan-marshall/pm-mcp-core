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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import de.cuioss.workflow.model.Clause;
import de.cuioss.workflow.model.Location;
import de.cuioss.workflow.model.StateBody;
import de.cuioss.workflow.model.Token;
import de.planmarshall.core.config.EffectiveConfigKey;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.ReservedKeywords;
import de.planmarshall.workflow.dsl.RefusalRule;

/**
 * A cursor over the tokens the shared core keeps of a clause or of a step and does not read: the plan dialect reads
 * them with the lexical rules of the workflow language of the product (PM-IMPL-5), so a clause means what it meant
 * before the core read the text.
 * <p>
 * The core hands over the text of a token and its place, not its kind; {@link #kindOf(String)} derives the kind from
 * the text by the rules of the lexer of the product. A defect is raised as a {@link Refusal} at the token it lies at,
 * or behind the last token of the line when the line ends too early.
 */
final class TokenCursor {

    /** The lexical kind of a token, as the lexer of the product names it. */
    enum Kind {
        /** A lower-case word. */
        IDENT,
        /** A word that holds an upper-case letter. */
        ENUM_VALUE,
        /** Digits only. */
        INT,
        /** A mark of the text format. */
        PUNCT,
        /** Anything else. */
        INVALID
    }

    static final String EXPECTED_BUT_FOUND = "expected %s but found '%s'";

    private static final String PARAMETER_NAME = "a parameter name";
    private static final String CONFIGURATION_KEY = "a configuration key";
    private static final String DOT = ".";
    private static final String SINGLE_MARKS = ".:,()[]<>|=?/";
    private static final Set<String> DOUBLE_MARKS = Set.of("->", "..");
    private static final Pattern PARAM_NAME = Pattern.compile("[a-z][a-z0-9_]*");
    private static final Pattern SEGMENT = Pattern.compile("[a-z][a-z0-9-]*");
    private static final Pattern POSITIVE_INT = Pattern.compile("[1-9]\\d*");

    private final List<Token> tokens;
    private final int endLine;
    private final int endColumn;
    private int position;

    private TokenCursor(List<Token> tokens, Location keyword, String keywordText) {
        this.tokens = tokens;
        endLine = keyword.line();
        endColumn = tokens.isEmpty() ? keyword.column() + keywordText.length()
                : tokens.getLast().location().column() + tokens.getLast().text().length();
    }

    static TokenCursor of(Clause clause) {
        return new TokenCursor(clause.tokens(), clause.location(), clause.keyword());
    }

    static TokenCursor of(StateBody.Step step) {
        return new TokenCursor(step.tokens(), step.location(), step.kind());
    }

    static Kind kindOf(String text) {
        if (DOUBLE_MARKS.contains(text) || text.length() == 1 && SINGLE_MARKS.contains(text)) {
            return Kind.PUNCT;
        }
        if (text.isEmpty()) {
            return Kind.INVALID;
        }
        if (text.chars().allMatch(TokenCursor::isDigit)) {
            return Kind.INT;
        }
        var first = text.charAt(0);
        if (isLowerCase(first) && text.chars().noneMatch(TokenCursor::isUpperCase)) {
            return Kind.IDENT;
        }
        return isLowerCase(first) || isUpperCase(first) ? Kind.ENUM_VALUE : Kind.INVALID;
    }

    static Refusal refuse(RefusalRule rule, Token at, String format, Object... arguments) {
        return new Refusal(rule, at.location().line(), at.location().column(), format.formatted(arguments));
    }

    static boolean isIdent(Token token) {
        return kindOf(token.text()) == Kind.IDENT;
    }

    boolean hasNext() {
        return position < tokens.size();
    }

    Token peek() {
        return tokens.get(position);
    }

    boolean peekIs(int offset, String text) {
        var at = position + offset;
        return at < tokens.size() && tokens.get(at).text().equals(text);
    }

    boolean consumeIf(String text) {
        if (hasNext() && peek().text().equals(text)) {
            position++;
            return true;
        }
        return false;
    }

    Token next(String what) {
        if (!hasNext()) {
            throw new Refusal(RefusalRule.STRUCTURE, endLine, endColumn,
                    "expected %s but the line ends".formatted(what));
        }
        return tokens.get(position++);
    }

    void expect(String text) {
        var quoted = "'" + text + "'";
        var token = next(quoted);
        if (!token.text().equals(text)) {
            throw refuse(RefusalRule.STRUCTURE, token, EXPECTED_BUT_FOUND, quoted, token.text());
        }
    }

    void expectEnd() {
        if (hasNext()) {
            throw refuse(RefusalRule.STRUCTURE, peek(), "unexpected '%s' at the end of the line", peek().text());
        }
    }

    String primitiveId() {
        var domain = checkedIdentifier("a primitive identifier '<domain>.<name>'");
        expect(DOT);
        return domain + DOT + checkedIdentifier("the name of a primitive");
    }

    String roleName() {
        return checkedIdentifier("a role name");
    }

    Token paramName() {
        var name = next(PARAMETER_NAME);
        rejectReserved(name, PARAMETER_NAME);
        if (!isIdent(name) || !PARAM_NAME.matcher(name.text()).matches()) {
            throw refuse(RefusalRule.STRUCTURE, name, EXPECTED_BUT_FOUND, PARAMETER_NAME, name.text());
        }
        return name;
    }

    String segment(String what) {
        var value = next(what);
        if (!isIdent(value) || !SEGMENT.matcher(value.text()).matches()) {
            throw refuse(RefusalRule.STRUCTURE, value, EXPECTED_BUT_FOUND, what, value.text());
        }
        return value.text();
    }

    String checkedIdentifier(String what) {
        var value = next(what);
        rejectReserved(value, what);
        return requireIdentifier(value, what).text();
    }

    Token identifier(String what) {
        return requireIdentifier(next(what), what);
    }

    Token enumValue() {
        var value = next("an enum value");
        var kind = kindOf(value.text());
        if (kind != Kind.IDENT && kind != Kind.ENUM_VALUE) {
            throw refuse(RefusalRule.STRUCTURE, value, EXPECTED_BUT_FOUND, "an enum value", value.text());
        }
        return value;
    }

    int positiveInt() {
        return intValue(false);
    }

    int intValue(boolean zeroAllowed) {
        var what = zeroAllowed ? "an integer" : "a positive integer";
        var value = next(what);
        var valid = kindOf(value.text()) == Kind.INT
                && (POSITIVE_INT.matcher(value.text()).matches() || zeroAllowed && "0".equals(value.text()));
        if (!valid) {
            throw refuse(RefusalRule.STRUCTURE, value, EXPECTED_BUT_FOUND, what, value.text());
        }
        try {
            return Integer.parseInt(value.text());
        } catch (NumberFormatException _) {
            throw refuse(RefusalRule.STRUCTURE, value, "the integer '%s' is out of range", value.text());
        }
    }

    CallValue callValue() {
        if (hasNext() && peek().text().equals("slot") && peekIs(1, DOT)) {
            next("the keyword 'slot'");
            expect(DOT);
            return new CallValue.SlotRef(paramName().text());
        }
        if (consumeIf("[")) {
            var values = new ArrayList<String>();
            if (consumeIf("]")) {
                return new CallValue.EnumList(values);
            }
            do {
                addDistinct(values, enumValue(), "list");
            } while (consumeIf(","));
            expect("]");
            return new CallValue.EnumList(values);
        }
        if (hasNext() && kindOf(peek().text()) == Kind.INT) {
            return new CallValue.IntValue(intValue(true));
        }
        return new CallValue.EnumValue(enumValue().text());
    }

    String configKey(Token start) {
        var first = requireIdentifier(start, CONFIGURATION_KEY);
        if (!EffectiveConfigKey.stems().contains(first.text())) {
            rejectReserved(first, CONFIGURATION_KEY);
        }
        var key = new StringBuilder(first.text());
        while (consumeIf(DOT)) {
            key.append('.').append(checkedIdentifier("a segment of a configuration key"));
        }
        return key.toString();
    }

    String configValue() {
        var value = new StringBuilder(enumValue().text());
        while (consumeIf(DOT)) {
            value.append('.').append(enumValue().text());
        }
        return value.toString();
    }

    <E extends Enum<E>> E keyword(Class<E> type, String what) {
        var constants = type.getEnumConstants();
        var keywords = Arrays.stream(constants).map(constant -> constant.name().toLowerCase(Locale.ROOT)).toList();
        var expected = "%s (%s)".formatted(what, listing(keywords));
        var value = next(expected);
        var index = isIdent(value) ? keywords.indexOf(value.text()) : -1;
        if (index < 0) {
            throw refuse(RefusalRule.STRUCTURE, value, EXPECTED_BUT_FOUND, expected, value.text());
        }
        return constants[index];
    }

    static void addDistinct(List<String> values, Token value, String container) {
        if (values.contains(value.text())) {
            throw refuse(RefusalRule.DUPLICATE_ID, value, "the value '%s' occurs twice in the %s", value.text(),
                    container);
        }
        values.add(value.text());
    }

    static void rejectReserved(Token value, String what) {
        if (isIdent(value) && ReservedKeywords.ALL.contains(value.text())) {
            throw refuse(RefusalRule.RESERVED_KEYWORD, value, "'%s' is a reserved keyword and cannot be %s",
                    value.text(), what);
        }
    }

    private static Token requireIdentifier(Token value, String what) {
        if (!isIdent(value)) {
            throw refuse(RefusalRule.STRUCTURE, value, EXPECTED_BUT_FOUND, what, value.text());
        }
        return value;
    }

    private static String listing(List<String> words) {
        if (words.size() == 1) {
            return words.getFirst();
        }
        return String.join(", ", words.subList(0, words.size() - 1)) + " or " + words.getLast();
    }

    private static boolean isDigit(int character) {
        return character >= '0' && character <= '9';
    }

    private static boolean isLowerCase(int character) {
        return character >= 'a' && character <= 'z';
    }

    private static boolean isUpperCase(int character) {
        return character >= 'A' && character <= 'Z';
    }
}
