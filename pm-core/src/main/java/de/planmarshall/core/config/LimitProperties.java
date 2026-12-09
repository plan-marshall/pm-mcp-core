/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Properties;
import lombok.experimental.UtilityClass;

/**
 * Reads a numeric limit from a properties resource of the calling module (PM-ARCH-8, PM-IMPL-5).
 * <p>
 * A limit is read when the constant that names it is initialized. A resource that is absent, a key that is absent and
 * a value that is not a non-negative integer are faults of the build and are never defaulted: the load fails with an
 * {@link IllegalStateException} naming the resource and, where it applies, the key, or with an
 * {@link UncheckedIOException} when the resource cannot be read. A limit that sizes an {@code int} quantity is read
 * through {@link #readInt(String, String)}, which refuses a value above {@link Integer#MAX_VALUE} the same way.
 *
 * @since 0.1
 */
@UtilityClass
public class LimitProperties {

    /**
     * Reads a non-negative limit from a classpath resource.
     *
     * @param resource the absolute classpath resource that holds the limit
     * @param key      the key of the limit in the resource
     * @return the value
     * @throws IllegalStateException if the resource is absent, the key is absent or the value is not a non-negative
     *                               integer
     * @throws UncheckedIOException  if the resource cannot be read
     */
    public static long read(String resource, String key) {
        Objects.requireNonNull(resource, "resource");
        Objects.requireNonNull(key, "key");
        var bytes = resourceBytes(resource);
        var properties = new Properties();
        try {
            properties.load(new ByteArrayInputStream(bytes));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("the limit resource '" + resource + "' holds a malformed escape at '"
                    + offendingKey(bytes) + "'", e);
        } catch (IOException e) {
            throw new UncheckedIOException("the limit resource '" + resource + "' cannot be read", e);
        }
        return value(properties, key, resource);
    }

    private static byte[] resourceBytes(String resource) {
        try (InputStream in = LimitProperties.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("the limit resource '" + resource + "' is absent");
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("the limit resource '" + resource + "' cannot be read", e);
        }
    }

    /**
     * @return the decoded key of the first logical line of the resource whose escape is malformed, or
     *         {@code "an unnamed key"} when that line has no separator
     */
    private static String offendingKey(byte[] bytes) {
        var lines = new String(bytes, StandardCharsets.ISO_8859_1).split("\\R", -1);
        var index = 0;
        while (index < lines.length) {
            var logical = new StringBuilder(lines[index]);
            while (continues(logical) && index + 1 < lines.length) {
                logical.setLength(logical.length() - 1);
                logical.append(lines[++index].stripLeading());
            }
            index++;
            var line = logical.toString().stripLeading();
            if (!isComment(line) && holdsMalformedEscape(line)) {
                var separator = separatorIndex(line);
                return separator < 0 ? "an unnamed key" : decodedKey(line.substring(0, separator));
            }
        }
        return "an unnamed key";
    }

    private static boolean isComment(String line) {
        return line.isEmpty() || line.startsWith("#") || line.startsWith("!");
    }

    /** @return whether the line ends in an odd number of backslashes, so the next line continues it */
    private static boolean continues(CharSequence line) {
        var backslashes = 0;
        var index = line.length() - 1;
        while (index >= 0 && line.charAt(index) == '\\') {
            backslashes++;
            index--;
        }
        return backslashes % 2 == 1;
    }

    private static boolean holdsMalformedEscape(String line) {
        var index = 0;
        while (index < line.length()) {
            var consumed = consumedByEscape(line, index);
            if (consumed < 0) {
                return true;
            }
            index += consumed;
        }
        return false;
    }

    /** @return the characters the escape at the index consumes, or {@code -1} when it is malformed */
    private static int consumedByEscape(String line, int index) {
        if (line.charAt(index) != '\\' || index + 1 >= line.length()) {
            return 1;
        }
        var next = line.charAt(index + 1);
        if (next == '\\' || next != 'u') {
            return 2;
        }
        if (index + 6 > line.length()) {
            return -1;
        }
        var escape = line.substring(index + 2, index + 6);
        return escape.chars().allMatch(character -> Character.digit(character, 16) >= 0) ? 6 : -1;
    }

    private static int separatorIndex(String line) {
        var escaped = false;
        for (var index = 0; index < line.length(); index++) {
            var character = line.charAt(index);
            if (escaped) {
                escaped = false;
            } else if (character == '\\') {
                escaped = true;
            } else if (isSeparator(character)) {
                return index;
            }
        }
        return -1;
    }

    private static boolean isSeparator(char character) {
        return character == '=' || character == ':' || character == ' ' || character == '\t' || character == '\f';
    }

    /**
     * @return the key with the escapes {@link Properties} decodes in a key removed; an escape that cannot be decoded is
     *         kept as written, so the diagnostic still names the key instead of failing while it builds the name
     */
    private static String decodedKey(String raw) {
        var decoded = new StringBuilder();
        var index = 0;
        while (index < raw.length()) {
            var consumed = consumedByEscape(raw, index);
            if (consumed < 0) {
                decoded.append(raw, index, index + 2);
                index += 2;
            } else if (consumed == 6) {
                decoded.append((char) Integer.parseInt(raw.substring(index + 2, index + 6), 16));
                index += 6;
            } else if (consumed == 2) {
                decoded.append(unescaped(raw.charAt(index + 1)));
                index += 2;
            } else {
                decoded.append(raw.charAt(index));
                index++;
            }
        }
        return decoded.toString().strip();
    }

    private static char unescaped(char escaped) {
        return switch (escaped) {
            case 't' -> '\t';
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 'f' -> '\f';
            default -> escaped;
        };
    }

    /**
     * Reads a non-negative limit that must fit an {@code int} from a classpath resource.
     * <p>
     * A limit that sizes an {@code int} quantity (a length, an index) is read through here, so a value above
     * {@link Integer#MAX_VALUE} is refused as the same fault of the build as a negative one, naming the resource and the
     * key, instead of failing the class's initialization with the bare arithmetic exception of a narrowing.
     *
     * @param resource the absolute classpath resource that holds the limit
     * @param key      the key of the limit in the resource
     * @return the value
     * @throws IllegalStateException if the resource is absent, the key is absent or the value is not a non-negative
     *                               integer of at most {@link Integer#MAX_VALUE}
     * @throws UncheckedIOException  if the resource cannot be read
     */
    public static int readInt(String resource, String key) {
        return intRanged(read(resource, key), key, resource);
    }

    /**
     * Narrows a limit already read to an {@code int}, refusing a value above {@link Integer#MAX_VALUE}.
     *
     * @param value    the non-negative limit
     * @param key      the key of the limit, named in a diagnostic
     * @param resource the resource the limit was read from, named in a diagnostic
     * @return the value as an {@code int}
     * @throws IllegalStateException if the value is above {@link Integer#MAX_VALUE}
     */
    static int intRanged(long value, String key, String resource) {
        if (value > Integer.MAX_VALUE) {
            throw new IllegalStateException("the limit '" + key + "' of '" + resource + "' is above "
                    + Integer.MAX_VALUE + ": " + value);
        }
        return (int) value;
    }

    /**
     * Reads a non-negative limit from properties that are already loaded.
     *
     * @param properties the properties that hold the limit
     * @param key        the key of the limit
     * @param resource   the resource the properties were read from, named in a diagnostic
     * @return the value
     * @throws IllegalStateException if the key is absent or the value is not a non-negative integer
     */
    public static long value(Properties properties, String key, String resource) {
        Objects.requireNonNull(properties, "properties");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(resource, "resource");
        var raw = properties.getProperty(key);
        if (raw == null) {
            throw new IllegalStateException("the limit key '" + key + "' is absent from '" + resource + "'");
        }
        long value;
        try {
            value = Long.parseLong(raw.strip());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("the limit '" + key + "' of '" + resource + "' is not a number: '"
                    + raw + "'", e);
        }
        if (value < 0) {
            throw new IllegalStateException("the limit '" + key + "' of '" + resource + "' is negative: " + value);
        }
        return value;
    }
}
