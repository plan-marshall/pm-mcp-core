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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * Reads a strict subset of TOML (Domain Extensions § Server-Owned Module Discovery, Python row; operator decision
 * 2026-10-29, decision 11B: a strict subset reader in {@code pm-core}, no library and no new dependency).
 * <p>
 * The supported constructs are tables ({@code [a.b]}), arrays of tables ({@code [[a]]}), dotted keys, basic and
 * literal strings (single-line and multi-line), integers, floats, booleans, arrays (also across lines) and inline
 * tables. Everything else — a date or time, hexadecimal, octal or binary integers, {@code inf} or {@code nan} — is an
 * unsupported construct: the reader reports {@code unsupported TOML construct} for the file and reads nothing from it,
 * never a guess. Container nesting is bounded so a hostile document cannot exhaust the stack.
 *
 * @since 0.1
 */
@UtilityClass
public final class TomlSubsetReader {

    private static final char SEPARATOR = '.';
    private static final char EQUALS = '=';
    private static final char COMMA = ',';
    private static final byte NONE = 0;
    private static final byte INTEGER = 1;
    private static final byte FLOAT = 2;
    private static final int MAX_DEPTH = 32;
    private static final String BARE_CARRIAGE_RETURN = "a bare carriage return";
    private static final String BARE_CARRIAGE_RETURN_IN_STRING = "a bare carriage return in a string";
    private static final String EMPTY_TABLE_NAME = "an empty table name";
    private static final String TABLE_OVER_SCALAR = "a table over the scalar key '%s'";

    /**
     * Parses a TOML document.
     *
     * @param content  the UTF-8 bytes of the document
     * @param fileName the file, as a refusal names it
     * @return the root table
     * @throws DescriptorParseException if the document carries a construct outside the supported subset
     */
    public static TomlValue.TomlTable parse(byte[] content, String fileName) {
        var text = new String(content, StandardCharsets.UTF_8);
        var root = new LinkedHashMap<String, Object>();
        Map<String, Object> current = root;
        var declared = Collections.newSetFromMap(new IdentityHashMap<Map<String, Object>, Boolean>());
        var dottedTables = Collections.newSetFromMap(new IdentityHashMap<Map<String, Object>, Boolean>());
        for (var raw : logicalLines(text, fileName)) {
            var statement = raw.strip();
            if (!statement.isEmpty()) {
                current = line(root, current, statement, fileName, declared, dottedTables);
            }
        }
        return (TomlValue.TomlTable) convert(root);
    }

    /**
     * Joins the lines of one statement while a bracket or a quoted string is still open, so an array or an inline table
     * whose declaration spans lines is read as one statement.
     *
     * @param text     the document
     * @param fileName the file, as a refusal names it
     * @return the logical statements
     */
    // One single-pass lexer keeps the quote and bracket state; splitting it would obscure the state machine.
    @SuppressWarnings({"java:S3776", "java:S135"})
    private static List<String> logicalLines(String text, String fileName) {
        var statements = new ArrayList<String>();
        var current = new StringBuilder();
        var depth = 0;
        var quote = 0;
        var triple = false;
        var start = 0;
        while (start <= text.length()) {
            var newline = text.indexOf('\n', start);
            var end = newline < 0 ? text.length() : newline;
            var contentEnd = end;
            if (newline >= 0 && contentEnd > start && text.charAt(contentEnd - 1) == '\r') {
                contentEnd--;
            }
            var line = text.substring(start, contentEnd);
            var kept = new StringBuilder();
            var index = 0;
            while (index < line.length()) {
                var character = line.charAt(index);
                if (character == '\r') {
                    throw unsupported(fileName, 0,
                            quote == 0 ? BARE_CARRIAGE_RETURN : BARE_CARRIAGE_RETURN_IN_STRING);
                }
                if (quote == 0) {
                    if (character == '#') {
                        break;
                    }
                    if (character == '"' || character == '\'') {
                        quote = character;
                        triple = index + 2 < line.length() && line.charAt(index + 1) == character
                                && line.charAt(index + 2) == character;
                        kept.append(character);
                        index++;
                        if (triple) {
                            kept.append(character).append(character);
                            index += 2;
                        }
                        continue;
                    }
                    if (character == '[' || character == '{') {
                        depth++;
                    } else if (character == ']' || character == '}') {
                        depth--;
                    }
                    kept.append(character);
                    index++;
                    continue;
                }
                if (triple) {
                    if (character == '\\' && quote == '"') {
                        kept.append(character);
                        if (index + 1 < line.length()) {
                            var next = line.charAt(index + 1);
                            if (next == '\r') {
                                throw unsupported(fileName, 0, BARE_CARRIAGE_RETURN_IN_STRING);
                            }
                            kept.append(next);
                            index += 2;
                        } else {
                            index++;
                        }
                        continue;
                    }
                    if (character == quote) {
                        var run = 0;
                        while (index + run < line.length() && line.charAt(index + run) == quote) {
                            run++;
                        }
                        kept.append(line, index, index + run);
                        index += run;
                        if (run >= 3) {
                            quote = 0;
                            triple = false;
                        }
                        continue;
                    }
                    kept.append(character);
                    index++;
                    continue;
                }
                if (character == '\\' && quote == '"') {
                    kept.append(character);
                    if (index + 1 < line.length()) {
                        var next = line.charAt(index + 1);
                        if (next == '\r') {
                            throw unsupported(fileName, 0, BARE_CARRIAGE_RETURN_IN_STRING);
                        }
                        kept.append(next);
                        index += 2;
                    } else {
                        index++;
                    }
                    continue;
                }
                if (character == quote) {
                    quote = 0;
                }
                kept.append(character);
                index++;
            }
            current.append(kept).append('\n');
            if (quote == 0 && depth <= 0) {
                statements.add(current.toString());
                current.setLength(0);
                depth = 0;
            }
            if (newline < 0) {
                break;
            }
            start = newline + 1;
        }
        if (quote != 0) {
            throw unsupported(fileName, 0, "an unterminated string");
        }
        if (!current.isEmpty()) {
            statements.add(current.toString());
        }
        return statements;
    }

    private static Map<String, Object> line(Map<String, Object> root, Map<String, Object> current,
            String statement, String fileName, Set<Map<String, Object>> declared,
            Set<Map<String, Object>> dottedTables) {
        if (statement.startsWith("[[")) {
            return arrayTable(root, statement, fileName);
        }
        if (statement.startsWith("[")) {
            return header(root, statement, fileName, declared, dottedTables);
        }
        pair(current, statement, fileName, declared, dottedTables);
        return current;
    }

    private static Map<String, Object> header(Map<String, Object> root, String statement, String fileName,
            Set<Map<String, Object>> declared, Set<Map<String, Object>> dottedTables) {
        if (!statement.endsWith("]")) {
            throw unsupported(fileName, 0, "an unterminated table header");
        }
        var header = statement.substring(1, statement.length() - 1).strip();
        var keys = keys(header, fileName);
        var table = navigateForHeader(root, keys, fileName);
        if (dottedTables.contains(table) || !declared.add(table)) {
            throw unsupported(fileName, 0, "the table '%s' declared twice".formatted(header));
        }
        return table;
    }

    private static Map<String, Object> navigateForHeader(Map<String, Object> root, List<String> keys,
            String fileName) {
        Map<String, Object> table = root;
        for (var index = 0; index < keys.size(); index++) {
            var key = keys.get(index);
            if (key.isEmpty()) {
                throw unsupported(fileName, 0, EMPTY_TABLE_NAME);
            }
            var member = table.get(key);
            if (member == null) {
                var created = new LinkedHashMap<String, Object>();
                table.put(key, created);
                table = created;
            } else if (member instanceof Map<?, ?> existing) {
                @SuppressWarnings("unchecked")
                var cast = (Map<String, Object>) existing;
                table = cast;
            } else if (member instanceof List<?> list && !list.isEmpty()
                    && list.getLast() instanceof Map<?, ?> last) {
                if (index == keys.size() - 1) {
                    throw unsupported(fileName, 0, "a table over the array of tables '%s'".formatted(key));
                }
                @SuppressWarnings("unchecked")
                var cast = (Map<String, Object>) last;
                table = cast;
            } else {
                throw unsupported(fileName, 0, TABLE_OVER_SCALAR.formatted(key));
            }
        }
        return table;
    }

    private static Map<String, Object> arrayTable(Map<String, Object> root, String statement, String fileName) {
        if (!statement.endsWith("]]")) {
            throw unsupported(fileName, 0, "an unterminated array-of-tables header");
        }
        var header = statement.substring(2, statement.length() - 2).strip();
        var keys = keys(header, fileName);
        var parent = navigate(root, keys.subList(0, keys.size() - 1), fileName);
        var leaf = keys.getLast();
        var existing = parent.get(leaf);
        List<Map<String, Object>> tables;
        if (existing == null) {
            tables = new ArrayList<>();
            parent.put(leaf, tables);
        } else if (existing instanceof List<?>) {
            @SuppressWarnings("unchecked")
            var cast = (List<Map<String, Object>>) existing;
            tables = cast;
        } else {
            throw unsupported(fileName, 0, "an array of tables over the key '%s'".formatted(leaf));
        }
        var table = new LinkedHashMap<String, Object>();
        tables.add(table);
        return table;
    }

    private static void pair(Map<String, Object> current, String statement, String fileName,
            Set<Map<String, Object>> declared, Set<Map<String, Object>> dottedTables) {
        var equals = indexOutsideQuotes(statement, EQUALS);
        if (equals < 0) {
            throw unsupported(fileName, 0, "a line that is neither a table nor a key/value pair");
        }
        var declaredKey = keys(statement.substring(0, equals).strip(), fileName);
        var valueText = statement.substring(equals + 1).strip();
        if (valueText.isEmpty()) {
            throw unsupported(fileName, 0, "a key without a value");
        }
        var parent = declaredKey.size() == 1 ? current
                : navigateDotted(current, declaredKey.subList(0, declaredKey.size() - 1), fileName, declared,
                        dottedTables);
        var leaf = declaredKey.getLast();
        if (parent.containsKey(leaf)) {
            throw unsupported(fileName, 0, "the key '%s' declared twice".formatted(leaf));
        }
        parent.put(leaf, value(valueText, fileName, 0));
    }

    private static Map<String, Object> navigateDotted(Map<String, Object> from, List<String> keys,
            String fileName, Set<Map<String, Object>> declared, Set<Map<String, Object>> dottedTables) {
        Map<String, Object> table = from;
        for (var key : keys) {
            if (key.isEmpty()) {
                throw unsupported(fileName, 0, EMPTY_TABLE_NAME);
            }
            var member = table.get(key);
            Map<String, Object> next;
            if (member == null) {
                next = new LinkedHashMap<>();
                table.put(key, next);
            } else if (member instanceof Map<?, ?> existing) {
                @SuppressWarnings("unchecked")
                var cast = (Map<String, Object>) existing;
                next = cast;
                if (declared.contains(next)) {
                    throw unsupported(fileName, 0, "the table '%s' is declared by a header".formatted(key));
                }
            } else if (member instanceof List<?>) {
                throw unsupported(fileName, 0, "a dotted key over the array of tables '%s'".formatted(key));
            } else {
                throw unsupported(fileName, 0, TABLE_OVER_SCALAR.formatted(key));
            }
            dottedTables.add(next);
            table = next;
        }
        return table;
    }

    private static Map<String, Object> navigate(Map<String, Object> root, List<String> keys, String fileName) {
        Map<String, Object> table = root;
        for (var key : keys) {
            if (key.isEmpty()) {
                throw unsupported(fileName, 0, EMPTY_TABLE_NAME);
            }
            var member = table.get(key);
            if (member == null) {
                var created = new LinkedHashMap<String, Object>();
                table.put(key, created);
                table = created;
            } else if (member instanceof Map<?, ?> existing) {
                @SuppressWarnings("unchecked")
                var cast = (Map<String, Object>) existing;
                table = cast;
            } else if (member instanceof List<?> list && !list.isEmpty()
                    && list.getLast() instanceof Map<?, ?> last) {
                @SuppressWarnings("unchecked")
                var cast = (Map<String, Object>) last;
                table = cast;
            } else {
                throw unsupported(fileName, 0, TABLE_OVER_SCALAR.formatted(key));
            }
        }
        return table;
    }

    private static TomlValue convert(Object value) {
        if (value instanceof Map<?, ?> members) {
            var converted = new LinkedHashMap<String, TomlValue>();
            members.forEach((name, member) -> converted.put(String.valueOf(name), convert(member)));
            return new TomlValue.TomlTable(converted);
        }
        if (value instanceof List<?> elements) {
            var converted = new ArrayList<TomlValue>();
            for (var element : elements) {
                converted.add(convert(element));
            }
            return new TomlValue.TomlArray(converted);
        }
        return (TomlValue) value;
    }

    private static TomlValue value(String text, String fileName, int depth) {
        if (depth > MAX_DEPTH) {
            throw unsupported(fileName, 0, "nested deeper than the %d of a document".formatted(MAX_DEPTH));
        }
        if (text.startsWith("\"\"\"") || text.startsWith("'''")) {
            return new TomlValue.TomlString(multiLineString(text, text.charAt(0), fileName));
        }
        if (text.startsWith("\"")) {
            return new TomlValue.TomlString(string(text, '"', fileName, true));
        }
        if (text.startsWith("'")) {
            return new TomlValue.TomlString(string(text, '\'', fileName, false));
        }
        if ("true".equals(text) || "false".equals(text)) {
            return new TomlValue.TomlBoolean(Boolean.parseBoolean(text));
        }
        if (text.startsWith("[")) {
            return array(text, fileName, depth);
        }
        if (text.startsWith("{")) {
            return inlineTable(text, fileName, depth);
        }
        return number(text, fileName);
    }

    private static TomlValue number(String text, String fileName) {
        var kind = numberKind(text);
        try {
            if (kind == INTEGER) {
                return new TomlValue.TomlInteger(Long.parseLong(text.replace("_", "")));
            }
            if (kind == FLOAT) {
                var value = Double.parseDouble(text.replace("_", ""));
                if (Double.isInfinite(value) || Double.isNaN(value)) {
                    throw unsupported(fileName, 0, "a float outside the range of a double");
                }
                return new TomlValue.TomlFloat(value);
            }
        } catch (NumberFormatException _) {
            throw unsupported(fileName, 0, "a number outside the range of a long");
        }
        throw unsupported(fileName, 0, "'%s'".formatted(text));
    }

    private static byte numberKind(String text) {
        if (isInteger(text)) {
            return INTEGER;
        }
        return isFloat(text) ? FLOAT : NONE;
    }

    private static boolean isInteger(String text) {
        var start = sign(text, 0);
        return start < text.length() && digits(text, start) == text.length();
    }

    private static boolean isFloat(String text) {
        var start = sign(text, 0);
        var end = digits(text, start);
        var fraction = false;
        var exponent = false;
        if (end < text.length() && text.charAt(end) == '.') {
            var afterFraction = digits(text, end + 1);
            fraction = afterFraction > end + 1;
            end = fraction ? afterFraction : end;
        }
        if (end < text.length() && (text.charAt(end) == 'e' || text.charAt(end) == 'E')) {
            var exponentStart = sign(text, end + 1);
            var afterExponent = digits(text, exponentStart);
            exponent = afterExponent > exponentStart;
            end = exponent ? afterExponent : end;
        }
        return end == text.length() && (fraction || exponent);
    }

    private static int sign(String text, int from) {
        if (from < text.length() && (text.charAt(from) == '+' || text.charAt(from) == '-')) {
            return from + 1;
        }
        return from;
    }

    private static int digits(String text, int from) {
        var index = from;
        var any = false;
        while (index < text.length()) {
            var character = text.charAt(index);
            if (Character.isDigit(character)) {
                any = true;
                index++;
            } else if (character == '_' && any && index + 1 < text.length()
                    && Character.isDigit(text.charAt(index + 1))) {
                index++;
            } else {
                break;
            }
        }
        return any ? index : from;
    }

    private static TomlValue.TomlArray array(String text, String fileName, int depth) {
        if (!text.endsWith("]")) {
            throw unsupported(fileName, 0, "an unterminated array");
        }
        var elements = new ArrayList<TomlValue>();
        var parts = split(text.substring(1, text.length() - 1), COMMA, fileName);
        for (var index = 0; index < parts.size(); index++) {
            var trimmed = parts.get(index).strip();
            if (trimmed.isEmpty()) {
                if (index != parts.size() - 1) {
                    throw unsupported(fileName, 0, "an empty array element");
                }
            } else {
                elements.add(value(trimmed, fileName, depth + 1));
            }
        }
        return new TomlValue.TomlArray(elements);
    }

    private static TomlValue.TomlTable inlineTable(String text, String fileName, int depth) {
        if (!text.endsWith("}")) {
            throw unsupported(fileName, 0, "an unterminated inline table");
        }
        var members = new LinkedHashMap<String, TomlValue>();
        var parts = split(text.substring(1, text.length() - 1), COMMA, fileName);
        for (var index = 0; index < parts.size(); index++) {
            var trimmed = parts.get(index).strip();
            if (trimmed.isEmpty()) {
                if (parts.size() == 1) {
                    continue;
                }
                throw unsupported(fileName, 0, "an empty inline table member");
            }
            var equals = indexOutsideQuotes(trimmed, EQUALS);
            if (equals < 0) {
                throw unsupported(fileName, 0, "an inline table member without a value");
            }
            var member = keys(trimmed.substring(0, equals).strip(), fileName);
            if (member.size() != 1) {
                throw unsupported(fileName, 0, "a dotted key in an inline table");
            }
            if (members.containsKey(member.getFirst())) {
                throw unsupported(fileName, 0, "the inline key '%s' declared twice".formatted(member.getFirst()));
            }
            members.put(member.getFirst(),
                    value(trimmed.substring(equals + 1).strip(), fileName, depth + 1));
        }
        return new TomlValue.TomlTable(members);
    }

    // One single-pass lexer keeps the quote and continuation state; splitting it would obscure the state machine.
    @SuppressWarnings({"java:S3776", "java:S135"})
    private static String multiLineString(String text, char quote, String fileName) {
        rejectControlCharacters(text, fileName);
        var result = new StringBuilder();
        var index = 3;
        if (index < text.length() && text.charAt(index) == '\r') {
            index++;
            if (index < text.length() && text.charAt(index) == '\n') {
                index++;
            }
        } else if (index < text.length() && text.charAt(index) == '\n') {
            index++;
        }
        while (index < text.length()) {
            var character = text.charAt(index);
            if (character == quote) {
                var run = 0;
                while (index + run < text.length() && text.charAt(index + run) == quote) {
                    run++;
                }
                if (run >= 3) {
                    if (run > 5) {
                        throw unsupported(fileName, 0, "a closing quote run longer than five quotes");
                    }
                    if (!text.substring(index + run).isBlank()) {
                        throw unsupported(fileName, 0, "content after a multi-line string");
                    }
                    result.append(String.valueOf(quote).repeat(run - 3));
                    return result.toString();
                }
                result.append(String.valueOf(quote).repeat(run));
                index += run;
                continue;
            }
            if (quote == '"' && character == '\\') {
                if (index + 1 >= text.length()) {
                    throw unsupported(fileName, 0, "an unterminated escape");
                }
                var probe = index + 1;
                while (probe < text.length() && (text.charAt(probe) == ' ' || text.charAt(probe) == '\t')) {
                    probe++;
                }
                if (probe < text.length() && (text.charAt(probe) == '\n'
                        || text.charAt(probe) == '\r' && probe + 1 < text.length()
                        && text.charAt(probe + 1) == '\n')) {
                    var skip = probe;
                    if (text.charAt(skip) == '\r') {
                        skip += 2;
                    } else {
                        skip++;
                    }
                    while (skip < text.length()) {
                        var next = text.charAt(skip);
                        if (next == ' ' || next == '\t' || next == '\n') {
                            skip++;
                        } else if (next == '\r' && skip + 1 < text.length() && text.charAt(skip + 1) == '\n') {
                            skip += 2;
                        } else {
                            break;
                        }
                    }
                    index = skip;
                    continue;
                }
                index = escape(text, index, result, fileName);
                continue;
            }
            if (character == '\r') {
                if (index + 1 < text.length() && text.charAt(index + 1) == '\n') {
                    result.append('\n');
                    index += 2;
                    continue;
                }
                throw unsupported(fileName, 0, BARE_CARRIAGE_RETURN_IN_STRING);
            }
            result.append(character);
            index++;
        }
        throw unsupported(fileName, 0, "an unterminated multi-line string");
    }

    private static String string(String text, char quote, String fileName, boolean escapes) {
        var closing = closing(text, quote);
        if (closing < 0 || closing != text.length() - 1) {
            throw unsupported(fileName, 0, "an unterminated string or content after it");
        }
        var body = text.substring(1, closing);
        if (body.indexOf('\n') >= 0 || body.indexOf('\r') >= 0) {
            throw unsupported(fileName, 0, "a physical newline in a string");
        }
        rejectControlCharacters(body, fileName);
        if (!escapes) {
            return body;
        }
        var result = new StringBuilder();
        var index = 0;
        while (index < body.length()) {
            var character = body.charAt(index);
            if (character == '\\') {
                if (index + 1 >= body.length()) {
                    throw unsupported(fileName, 0, "an unterminated escape");
                }
                index = escape(body, index, result, fileName);
            } else {
                result.append(character);
                index++;
            }
        }
        return result.toString();
    }

    private static int closing(String text, char quote) {
        var index = 1;
        while (index < text.length()) {
            var character = text.charAt(index);
            if (character == '\\' && quote == '"') {
                index += 2;
            } else if (character == quote) {
                return index;
            } else {
                index++;
            }
        }
        return -1;
    }

    private static int escape(String body, int backslash, StringBuilder result, String fileName) {
        var marker = body.charAt(backslash + 1);
        switch (marker) {
            case '"' -> result.append('"');
            case '\\' -> result.append('\\');
            case 'b' -> result.append('\b');
            case 't' -> result.append('\t');
            case 'n' -> result.append('\n');
            case 'f' -> result.append('\f');
            case 'r' -> result.append('\r');
            case 'u' -> result.append(unicode(body, backslash + 2, 4, fileName));
            case 'U' -> result.append(unicode(body, backslash + 2, 8, fileName));
            default -> throw unsupported(fileName, 0, "the escape '\\%s'".formatted(marker));
        }
        if (marker == 'u') {
            return backslash + 6;
        }
        if (marker == 'U') {
            return backslash + 10;
        }
        return backslash + 2;
    }

    private static String unicode(String body, int from, int length, String fileName) {
        if (from + length > body.length()) {
            throw unsupported(fileName, 0, "a truncated unicode escape");
        }
        try {
            var codePoint = Integer.parseInt(body.substring(from, from + length), 16);
            if (codePoint >= 0xD800 && codePoint <= 0xDFFF) {
                throw unsupported(fileName, 0, "a unicode escape naming a surrogate");
            }
            return new String(Character.toChars(codePoint));
        } catch (IllegalArgumentException _) {
            throw unsupported(fileName, 0, "a unicode escape outside the code point range");
        }
    }

    private static int indexOutsideQuotes(String text, char wanted) {
        var quote = 0;
        var index = 0;
        while (index < text.length()) {
            var character = text.charAt(index);
            if (quote == 0 && character == wanted) {
                return index;
            }
            if (quote == 0 && (character == '"' || character == '\'')) {
                quote = character;
            } else if (quote != 0 && character == '\\' && quote == '"') {
                index++;
            } else if (quote != 0 && character == quote) {
                quote = 0;
            }
            index++;
        }
        return -1;
    }

    private static void rejectControlCharacters(String text, String fileName) {
        for (var index = 0; index < text.length(); index++) {
            var character = text.charAt(index);
            if ((character < 0x20 && character != '\t' && character != '\n' && character != '\r')
                    || character == 0x7f) {
                throw unsupported(fileName, 0, "a control character in a string");
            }
        }
    }

    // One single-pass lexer keeps the quote and bracket state; splitting it would obscure the state machine.
    @SuppressWarnings({"java:S3776", "java:S135"})
    private static List<String> split(String body, char separator, String fileName) {
        var parts = new ArrayList<String>();
        var from = 0;
        var depth = 0;
        var quote = 0;
        var triple = false;
        var index = 0;
        while (index < body.length()) {
            var character = body.charAt(index);
            if (quote == 0) {
                if (character == '[' || character == '{') {
                    depth++;
                } else if (character == ']' || character == '}') {
                    depth--;
                } else if (character == '"' || character == '\'') {
                    quote = character;
                    triple = index + 2 < body.length() && body.charAt(index + 1) == character
                            && body.charAt(index + 2) == character;
                    index += triple ? 3 : 1;
                    continue;
                } else if (character == separator && depth == 0) {
                    parts.add(body.substring(from, index));
                    from = index + 1;
                }
                index++;
                continue;
            }
            if (character == '\\' && quote == '"') {
                index += index + 1 < body.length() ? 2 : 1;
                continue;
            }
            if (character == quote) {
                if (triple) {
                    var run = 0;
                    while (index + run < body.length() && body.charAt(index + run) == quote) {
                        run++;
                    }
                    index += run;
                    if (run >= 3) {
                        quote = 0;
                        triple = false;
                    }
                    continue;
                }
                quote = 0;
            }
            index++;
        }
        if (quote != 0) {
            throw unsupported(fileName, 0, "an unterminated string");
        }
        parts.add(body.substring(from));
        return parts;
    }

    private static List<String> keys(String declared, String fileName) {
        if (declared.isEmpty()) {
            throw unsupported(fileName, 0, "an empty key");
        }
        var parts = new ArrayList<String>();
        for (var part : split(declared, SEPARATOR, fileName)) {
            var trimmed = part.strip();
            if (trimmed.isEmpty()) {
                throw unsupported(fileName, 0, "an empty key segment");
            }
            parts.add(key(trimmed, fileName));
        }
        if (parts.size() > MAX_DEPTH) {
            throw unsupported(fileName, 0, "a table nested deeper than the %d of a document".formatted(MAX_DEPTH));
        }
        return parts;
    }

    private static String key(String text, String fileName) {
        if (text.startsWith("\"")) {
            return string(text, '"', fileName, true);
        }
        if (text.startsWith("'")) {
            return string(text, '\'', fileName, false);
        }
        for (var index = 0; index < text.length(); index++) {
            if (!isBareKeyCharacter(text.charAt(index))) {
                throw unsupported(fileName, 0, "the bare key '%s'".formatted(text));
            }
        }
        return text;
    }

    private static boolean isBareKeyCharacter(char character) {
        return character >= 'a' && character <= 'z' || character >= 'A' && character <= 'Z'
                || character >= '0' && character <= '9' || character == '_' || character == '-';
    }

    private static DescriptorParseException unsupported(String fileName, int line, String construct) {
        var suffix = line > 0 ? " (line %d)".formatted(line + 1) : "";
        return new DescriptorParseException("%s: unsupported TOML construct: %s%s".formatted(fileName, construct,
                suffix));
    }
}
