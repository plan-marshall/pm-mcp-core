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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.experimental.UtilityClass;

/**
 * Reads a strict subset of TOML (Domain Extensions § Server-Owned Module Discovery, Python row; operator decision
 * 2026-10-29, decision 11B: a strict subset reader in {@code pm-core}, no library and no new dependency).
 * <p>
 * The supported constructs are tables ({@code [a.b]}), dotted keys, basic and literal strings, integers, floats,
 * booleans, arrays and inline tables. Everything else — an array of tables ({@code [[a]]}), a multi-line string, a
 * date or time, hexadecimal, octal or binary integers, {@code inf} or {@code nan} — is an unsupported construct:
 * the reader reports {@code unsupported TOML construct} for the file and reads nothing from it, never a guess.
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
        var lines = text.split("\\R", -1);
        for (var index = 0; index < lines.length; index++) {
            var statement = stripComment(lines[index]).strip();
            if (!statement.isEmpty()) {
                current = line(root, current, statement, fileName, index);
            }
        }
        return (TomlValue.TomlTable) convert(root);
    }

    private static Map<String, Object> line(Map<String, Object> root, Map<String, Object> current,
            String statement, String fileName, int line) {
        if (statement.startsWith("[[")) {
            throw unsupported(fileName, line, "an array of tables");
        }
        if (statement.startsWith("[")) {
            return header(root, statement, fileName, line);
        }
        pair(current, statement, fileName, line);
        return current;
    }

    private static Map<String, Object> header(Map<String, Object> root, String statement, String fileName,
            int line) {
        if (!statement.endsWith("]")) {
            throw unsupported(fileName, line, "an unterminated table header");
        }
        var header = statement.substring(1, statement.length() - 1).strip();
        return navigate(root, keys(header, fileName), fileName);
    }

    private static void pair(Map<String, Object> current, String statement, String fileName, int line) {
        var equals = indexOutsideQuotes(statement, EQUALS);
        if (equals < 0) {
            throw unsupported(fileName, line, "a line that is neither a table nor a key/value pair");
        }
        var declaredKey = keys(statement.substring(0, equals).strip(), fileName);
        var valueText = statement.substring(equals + 1).strip();
        if (valueText.isEmpty()) {
            throw unsupported(fileName, line, "a key without a value");
        }
        var parent = declaredKey.size() == 1 ? current
                : navigate(current, declaredKey.subList(0, declaredKey.size() - 1), fileName);
        var leaf = declaredKey.getLast();
        if (parent.containsKey(leaf)) {
            throw unsupported(fileName, line, "the key '%s' declared twice".formatted(leaf));
        }
        parent.put(leaf, value(valueText, fileName, line));
    }

    private static Map<String, Object> navigate(Map<String, Object> root, List<String> keys, String fileName) {
        Map<String, Object> table = root;
        for (var key : keys) {
            if (key.isEmpty()) {
                throw unsupported(fileName, 0, "an empty table name");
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
            } else {
                throw unsupported(fileName, 0, "a table over the scalar key '%s'".formatted(key));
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
        return (TomlValue) value;
    }

    private static TomlValue value(String text, String fileName, int line) {
        if (text.startsWith("\"\"\"") || text.startsWith("'''")) {
            throw unsupported(fileName, line, "a multi-line string");
        }
        if (text.length() >= 2 && text.startsWith("\"")) {
            return new TomlValue.TomlString(basicString(text, fileName, line));
        }
        if (text.length() >= 2 && text.startsWith("'")) {
            return new TomlValue.TomlString(literalString(text, fileName, line));
        }
        if ("true".equals(text) || "false".equals(text)) {
            return new TomlValue.TomlBoolean(Boolean.parseBoolean(text));
        }
        if (text.startsWith("[")) {
            return array(text, fileName, line);
        }
        if (text.startsWith("{")) {
            return inlineTable(text, fileName, line);
        }
        return number(text, fileName, line);
    }

    private static TomlValue number(String text, String fileName, int line) {
        var kind = numberKind(text);
        try {
            if (kind == INTEGER) {
                return new TomlValue.TomlInteger(Long.parseLong(text.replace("_", "")));
            }
            if (kind == FLOAT) {
                var value = Double.parseDouble(text.replace("_", ""));
                if (Double.isInfinite(value) || Double.isNaN(value)) {
                    throw unsupported(fileName, line, "a float outside the range of a double");
                }
                return new TomlValue.TomlFloat(value);
            }
        } catch (NumberFormatException _) {
            throw unsupported(fileName, line, "a number outside the range of a long");
        }
        throw unsupported(fileName, line, "'%s'".formatted(text));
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
            if (character == '_') {
                index++;
            } else if (Character.isDigit(character)) {
                any = true;
                index++;
            } else {
                break;
            }
        }
        return any ? index : from;
    }

    private static TomlValue.TomlArray array(String text, String fileName, int line) {
        if (!text.endsWith("]")) {
            throw unsupported(fileName, line, "an unterminated array");
        }
        var elements = new ArrayList<TomlValue>();
        for (var element : split(text.substring(1, text.length() - 1), COMMA, fileName, line)) {
            var trimmed = element.strip();
            if (!trimmed.isEmpty()) {
                elements.add(value(trimmed, fileName, line));
            }
        }
        return new TomlValue.TomlArray(elements);
    }

    private static TomlValue.TomlTable inlineTable(String text, String fileName, int line) {
        if (!text.endsWith("}")) {
            throw unsupported(fileName, line, "an unterminated inline table");
        }
        var members = new LinkedHashMap<String, TomlValue>();
        for (var part : split(text.substring(1, text.length() - 1), COMMA, fileName, line)) {
            var trimmed = part.strip();
            if (!trimmed.isEmpty()) {
                var equals = indexOutsideQuotes(trimmed, EQUALS);
                if (equals < 0) {
                    throw unsupported(fileName, line, "an inline table member without a value");
                }
                var member = keys(trimmed.substring(0, equals).strip(), fileName);
                if (member.size() != 1) {
                    throw unsupported(fileName, line, "a dotted key in an inline table");
                }
                members.put(member.getFirst(),
                        value(trimmed.substring(equals + 1).strip(), fileName, line));
            }
        }
        return new TomlValue.TomlTable(members);
    }

    private static String basicString(String text, String fileName, int line) {
        if (text.length() < 2 || !text.endsWith("\"") || !isClosed(text, '"')) {
            throw unsupported(fileName, line, "an unterminated string");
        }
        var body = text.substring(1, text.length() - 1);
        var result = new StringBuilder();
        var index = 0;
        while (index < body.length()) {
            var character = body.charAt(index);
            if (character == '\\') {
                if (index + 1 >= body.length()) {
                    throw unsupported(fileName, line, "an unterminated escape");
                }
                index = escape(body, index, result, fileName, line);
            } else {
                result.append(character);
                index++;
            }
        }
        return result.toString();
    }

    private static String literalString(String text, String fileName, int line) {
        if (text.length() < 2 || !text.endsWith("'") || !isClosed(text, '\'')) {
            throw unsupported(fileName, line, "an unterminated literal string");
        }
        return text.substring(1, text.length() - 1);
    }

    private static int escape(String body, int backslash, StringBuilder result, String fileName, int line) {
        var marker = body.charAt(backslash + 1);
        switch (marker) {
            case '"' -> result.append('"');
            case '\\' -> result.append('\\');
            case 'b' -> result.append('\b');
            case 't' -> result.append('\t');
            case 'n' -> result.append('\n');
            case 'f' -> result.append('\f');
            case 'r' -> result.append('\r');
            case 'u' -> result.append(unicode(body, backslash + 2, 4, fileName, line));
            case 'U' -> result.append(unicode(body, backslash + 2, 8, fileName, line));
            default -> throw unsupported(fileName, line, "the escape '\\%s'".formatted(marker));
        }
        if (marker == 'u') {
            return backslash + 6;
        }
        if (marker == 'U') {
            return backslash + 10;
        }
        return backslash + 2;
    }

    private static String unicode(String body, int from, int length, String fileName, int line) {
        if (from + length > body.length()) {
            throw unsupported(fileName, line, "a truncated unicode escape");
        }
        try {
            var codePoint = Integer.parseInt(body.substring(from, from + length), 16);
            return new String(Character.toChars(codePoint));
        } catch (IllegalArgumentException _) {
            throw unsupported(fileName, line, "a unicode escape outside the code point range");
        }
    }

    private static boolean isClosed(String text, char quote) {
        var count = 0;
        var index = 0;
        while (index < text.length()) {
            var character = text.charAt(index);
            if (character == '\\' && quote == '"') {
                index += 2;
            } else {
                count = character == quote ? count + 1 : count;
                index++;
            }
        }
        return count % 2 == 0;
    }

    private static String stripComment(String line) {
        var quote = 0;
        var index = 0;
        while (index < line.length()) {
            var character = line.charAt(index);
            if (quote == 0 && character == '#') {
                return line.substring(0, index);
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
        return line;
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

    // One single-pass lexer keeps the quote and bracket state; splitting it would obscure the state machine.
    @SuppressWarnings("java:S3776")
    private static List<String> split(String body, char separator, String fileName, int line) {
        var parts = new ArrayList<String>();
        var from = 0;
        var depth = 0;
        var quote = 0;
        var index = 0;
        while (index < body.length()) {
            var character = body.charAt(index);
            if (quote == 0 && (character == '[' || character == '{')) {
                depth++;
            } else if (quote == 0 && (character == ']' || character == '}')) {
                depth--;
            } else if (quote == 0 && (character == '"' || character == '\'')) {
                quote = character;
            } else if (quote != 0 && character == '\\' && quote == '"') {
                index++;
            } else if (quote != 0 && character == quote) {
                quote = 0;
            } else if (quote == 0 && character == separator && depth == 0) {
                parts.add(body.substring(from, index));
                from = index + 1;
            }
            index++;
        }
        if (quote != 0) {
            throw unsupported(fileName, line, "an unterminated string");
        }
        parts.add(body.substring(from));
        return parts;
    }

    private static List<String> keys(String declared, String fileName) {
        if (declared.isEmpty()) {
            throw unsupported(fileName, 0, "an empty key");
        }
        var parts = new ArrayList<String>();
        for (var part : split(declared, SEPARATOR, fileName, 0)) {
            var trimmed = part.strip();
            if (trimmed.isEmpty()) {
                throw unsupported(fileName, 0, "an empty key segment");
            }
            parts.add(key(trimmed, fileName));
        }
        return parts;
    }

    private static String key(String text, String fileName) {
        if (text.startsWith("\"")) {
            return basicString(text, fileName, 0);
        }
        if (text.startsWith("'")) {
            return literalString(text, fileName, 0);
        }
        return text;
    }

    private static DescriptorParseException unsupported(String fileName, int line, String construct) {
        var suffix = line > 0 ? " (line %d)".formatted(line + 1) : "";
        return new DescriptorParseException("%s: unsupported TOML construct: %s%s".formatted(fileName, construct,
                suffix));
    }
}
