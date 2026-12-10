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
import java.util.regex.Pattern;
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

    private static final Pattern INTEGER = Pattern.compile("[+-]?\\d(?:_?\\d)*");

    private static final Pattern FLOAT = Pattern.compile(
            "[+-]?(?:\\d(?:_?\\d)*)?\\.\\d(?:_?\\d)*(?:[eE][+-]?\\d+)?|[+-]?\\d(?:_?\\d)*[eE][+-]?\\d+");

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
        for (int index = 0; index < lines.length; index++) {
            var statement = stripComment(lines[index]).strip();
            if (statement.isEmpty()) {
                continue;
            }
            if (statement.startsWith("[[")) {
                throw unsupported(fileName, index, "an array of tables");
            }
            if (statement.startsWith("[")) {
                if (!statement.endsWith("]")) {
                    throw unsupported(fileName, index, "an unterminated table header");
                }
                var header = statement.substring(1, statement.length() - 1).strip();
                current = navigate(root, keys(header, fileName), fileName);
                continue;
            }
            var equals = indexOutsideQuotes(statement, '=');
            if (equals < 0) {
                throw unsupported(fileName, index, "a line that is neither a table nor a key/value pair");
            }
            var declaredKey = keys(statement.substring(0, equals).strip(), fileName);
            var valueText = statement.substring(equals + 1).strip();
            if (valueText.isEmpty()) {
                throw unsupported(fileName, index, "a key without a value");
            }
            var parent = declaredKey.size() == 1 ? current
                    : navigate(current, declaredKey.subList(0, declaredKey.size() - 1), fileName);
            var leaf = declaredKey.getLast();
            if (parent.containsKey(leaf)) {
                throw unsupported(fileName, index, "the key '%s' declared twice".formatted(leaf));
            }
            parent.put(leaf, value(valueText, fileName, index));
        }
        return (TomlValue.TomlTable) convert(root);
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
        if (INTEGER.matcher(text).matches()) {
            try {
                return new TomlValue.TomlInteger(Long.parseLong(text.replace("_", "")));
            } catch (NumberFormatException _) {
                throw unsupported(fileName, line, "an integer outside the range of a long");
            }
        }
        if (FLOAT.matcher(text).matches()) {
            var value = Double.parseDouble(text.replace("_", ""));
            if (Double.isInfinite(value) || Double.isNaN(value)) {
                throw unsupported(fileName, line, "a float outside the range of a double");
            }
            return new TomlValue.TomlFloat(value);
        }
        throw unsupported(fileName, line, "'%s'".formatted(text));
    }

    private static TomlValue.TomlArray array(String text, String fileName, int line) {
        if (!text.endsWith("]")) {
            throw unsupported(fileName, line, "an unterminated array");
        }
        var elements = new ArrayList<TomlValue>();
        for (var element : split(text.substring(1, text.length() - 1), ',', fileName, line)) {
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
        for (var pair : split(text.substring(1, text.length() - 1), ',', fileName, line)) {
            var trimmed = pair.strip();
            if (trimmed.isEmpty()) {
                continue;
            }
            var equals = indexOutsideQuotes(trimmed, '=');
            if (equals < 0) {
                throw unsupported(fileName, line, "an inline table member without a value");
            }
            var declaredKey = keys(trimmed.substring(0, equals).strip(), fileName);
            if (declaredKey.size() != 1) {
                throw unsupported(fileName, line, "a dotted key in an inline table");
            }
            members.put(declaredKey.getFirst(), value(trimmed.substring(equals + 1).strip(), fileName, line));
        }
        return new TomlValue.TomlTable(members);
    }

    private static String basicString(String text, String fileName, int line) {
        if (text.length() < 2 || !text.endsWith("\"") || !isClosed(text, '"')) {
            throw unsupported(fileName, line, "an unterminated string");
        }
        var body = text.substring(1, text.length() - 1);
        var result = new StringBuilder();
        for (int index = 0; index < body.length(); index++) {
            var character = body.charAt(index);
            if (character != '\\') {
                result.append(character);
                continue;
            }
            if (++index >= body.length()) {
                throw unsupported(fileName, line, "an unterminated escape");
            }
            result.append(escape(body.charAt(index), body, index, fileName, line));
        }
        return result.toString();
    }

    private static String literalString(String text, String fileName, int line) {
        if (text.length() < 2 || !text.endsWith("'") || !isClosed(text, '\'')) {
            throw unsupported(fileName, line, "an unterminated literal string");
        }
        return text.substring(1, text.length() - 1);
    }

    private static String escape(char marker, String body, int index, String fileName, int line) {
        return switch (marker) {
            case '"' -> "\"";
            case '\\' -> "\\";
            case 'b' -> "\b";
            case 't' -> "\t";
            case 'n' -> "\n";
            case 'f' -> "\f";
            case 'r' -> "\r";
            case 'u' -> unicode(body, index + 1, 4, fileName, line);
            case 'U' -> unicode(body, index + 1, 8, fileName, line);
            default -> throw unsupported(fileName, line, "the escape '\\%s'".formatted(marker));
        };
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
        int count = 0;
        for (int index = 0; index < text.length(); index++) {
            if (text.charAt(index) == '\\' && quote == '"') {
                index++;
            } else if (text.charAt(index) == quote) {
                count++;
            }
        }
        return count % 2 == 0;
    }

    private static String stripComment(String line) {
        char quote = 0;
        for (int index = 0; index < line.length(); index++) {
            var character = line.charAt(index);
            if (quote == 0) {
                if (character == '"' || character == '\'') {
                    quote = character;
                } else if (character == '#') {
                    return line.substring(0, index);
                }
            } else if (character == '\\' && quote == '"') {
                index++;
            } else if (character == quote) {
                quote = 0;
            }
        }
        return line;
    }

    private static int indexOutsideQuotes(String text, char wanted) {
        char quote = 0;
        for (int index = 0; index < text.length(); index++) {
            var character = text.charAt(index);
            if (quote == 0) {
                if (character == wanted) {
                    return index;
                }
                if (character == '"' || character == '\'') {
                    quote = character;
                }
            } else if (character == '\\' && quote == '"') {
                index++;
            } else if (character == quote) {
                quote = 0;
            }
        }
        return -1;
    }

    private static List<String> split(String body, char separator, String fileName, int line) {
        var parts = new ArrayList<String>();
        int from = 0;
        int depth = 0;
        char quote = 0;
        for (int index = 0; index < body.length(); index++) {
            var character = body.charAt(index);
            if (quote == 0) {
                switch (character) {
                    case '[', '{' -> depth++;
                    case ']', '}' -> depth--;
                    case '"', '\'' -> quote = character;
                    default -> {
                        if (character == separator && depth == 0) {
                            parts.add(body.substring(from, index));
                            from = index + 1;
                        }
                    }
                }
            } else if (character == '\\' && quote == '"') {
                index++;
            } else if (character == quote) {
                quote = 0;
            }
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
        for (var part : split(declared, '.', fileName, 0)) {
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
