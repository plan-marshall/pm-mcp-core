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
import java.util.List;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Reads the subset of a Gradle {@code settings.gradle(.kts)} that declares the subproject paths (Domain Extensions §
 * Server-Owned Module Discovery, Gradle row).
 * <p>
 * The reader is line-oriented: it reads the {@code rootProject.name} and every {@code include} line, each quoted
 * project path normalised from Gradle's {@code :a:b} notation to the repository-relative directory {@code a/b}. Plugins,
 * source sets, profiles and dependencies are never parsed from a build file (Domain Extensions § What a File Declares,
 * What the Build Tool Computes). A line the reader does not recognise is not a declared subproject and is ignored.
 *
 * @since 0.1
 */
@UtilityClass
public final class GradleDescriptorParser {

    private static final String INCLUDE = "include";
    private static final String ROOT_PROJECT_NAME = "rootProject.name";

    /**
     * The facts a Gradle settings descriptor declares literally.
     *
     * @param rootProjectName   the {@code rootProject.name}, {@code null} where the settings declare none
     * @param includedProjects  the included subproject directories, in document order
     * @since 0.1
     */
    public record GradleSettings(@Nullable String rootProjectName, List<String> includedProjects) {

        /**
         * @param rootProjectName  the root project name
         * @param includedProjects the included subproject directories
         */
        public GradleSettings {
            includedProjects = List.copyOf(includedProjects);
        }
    }

    /**
     * Parses one {@code settings.gradle} or {@code settings.gradle.kts}.
     *
     * @param content        the bytes of the settings file
     * @param descriptorPath the descriptor path, as a diagnostic names it
     * @return the declared facts
     * @throws DescriptorParseException if the file carries an unbalanced quoted string
     */
    public static GradleSettings parse(byte[] content, String descriptorPath) {
        var text = new String(content, StandardCharsets.UTF_8);
        var included = new ArrayList<String>();
        String rootProjectName = null;
        for (var raw : logicalLines(text)) {
            var statement = raw.strip();
            if (statement.isEmpty()) {
                continue;
            }
            if (isInclude(statement)) {
                included.addAll(projectPaths(statement.substring(INCLUDE.length()), descriptorPath));
            } else if (statement.startsWith(ROOT_PROJECT_NAME)) {
                var quoted = quotedValues(statement, descriptorPath);
                rootProjectName = quoted.isEmpty() ? null : quoted.getFirst();
            }
        }
        return new GradleSettings(rootProjectName, included);
    }

    /**
     * Joins the lines of one statement while a bracket or a quoted string is still open, so an {@code include(} call
     * that spans lines is read as one statement.
     *
     * @param text the settings file
     * @return the logical statements
     */
    private static List<String> logicalLines(String text) {
        var statements = new ArrayList<String>();
        var current = new StringBuilder();
        var balance = new Balance(0, 0);
        for (var line : stripBlockComments(text).split("\\R", -1)) {
            var stripped = stripComment(line);
            current.append(stripped).append(' ');
            balance = balance(stripped, balance);
            if (balance.depth() <= 0 && balance.quote() == 0) {
                statements.add(current.toString());
                current.setLength(0);
            }
        }
        if (!current.isEmpty()) {
            statements.add(current.toString());
        }
        return statements;
    }

    private static Balance balance(String text, Balance balance) {
        var depth = balance.depth();
        var quote = balance.quote();
        var index = 0;
        while (index < text.length()) {
            var character = text.charAt(index);
            if (quote == 0) {
                if (character == '\'' || character == '"') {
                    quote = character;
                } else if (character == '(' || character == '[' || character == '{') {
                    depth++;
                } else if (character == ')' || character == ']' || character == '}') {
                    depth--;
                }
            } else if (character == '\\') {
                index++;
            } else if (character == quote) {
                quote = 0;
            }
            index++;
        }
        return new Balance(depth, quote);
    }

    private record Balance(int depth, int quote) {
    }

    private static List<String> projectPaths(String arguments, String descriptorPath) {
        return quotedValues(arguments, descriptorPath).stream().map(GradleDescriptorParser::normalise).toList();
    }

    private static String normalise(String gradlePath) {
        var path = gradlePath.startsWith(":") ? gradlePath.substring(1) : gradlePath;
        return path.replace(':', '/');
    }

    private static boolean isInclude(String statement) {
        if (!statement.startsWith(INCLUDE)) {
            return false;
        }
        if (statement.length() == INCLUDE.length()) {
            return true;
        }
        var next = statement.charAt(INCLUDE.length());
        return !Character.isLetterOrDigit(next) && next != '_';
    }

    // One pass over the text keeps the block-comment and quote state; splitting it would obscure the state machine.
    @SuppressWarnings("java:S3776")
    private static String stripBlockComments(String text) {
        var builder = new StringBuilder(text.length());
        var quote = 0;
        var inBlock = false;
        var index = 0;
        while (index < text.length()) {
            var character = text.charAt(index);
            if (inBlock) {
                if (character == '*' && index + 1 < text.length() && text.charAt(index + 1) == '/') {
                    inBlock = false;
                    builder.append("  ");
                    index += 2;
                } else {
                    builder.append(character == '\n' || character == '\r' ? character : ' ');
                    index++;
                }
            } else if (quote == 0 && character == '/' && index + 1 < text.length()
                    && text.charAt(index + 1) == '*') {
                inBlock = true;
                builder.append("  ");
                index += 2;
            } else if (quote != 0 && character == '\\' && index + 1 < text.length()) {
                builder.append(character).append(text.charAt(index + 1));
                index += 2;
            } else {
                if (quote == 0 && (character == '\'' || character == '"')) {
                    quote = character;
                } else if (quote != 0 && character == quote) {
                    quote = 0;
                }
                builder.append(character);
                index++;
            }
        }
        return builder.toString();
    }

    private static String stripComment(String line) {
        var quote = 0;
        var index = 0;
        while (index < line.length()) {
            var character = line.charAt(index);
            if (quote == 0 && character == '/' && index + 1 < line.length() && line.charAt(index + 1) == '/') {
                return line.substring(0, index);
            }
            if (quote == 0 && (character == '\'' || character == '"')) {
                quote = character;
            } else if (quote != 0 && character == '\\') {
                index++;
            } else if (quote != 0 && character == quote) {
                quote = 0;
            }
            index++;
        }
        return line;
    }

    private static List<String> quotedValues(String text, String descriptorPath) {
        var values = new ArrayList<String>();
        char quote = 0;
        var value = new StringBuilder();
        var index = 0;
        while (index < text.length()) {
            var character = text.charAt(index);
            if (quote == 0) {
                if (character == '\'' || character == '"') {
                    quote = character;
                    value.setLength(0);
                }
            } else if (character == '\\' && index + 1 < text.length()) {
                value.append(text.charAt(index + 1));
                index++;
            } else if (character == quote) {
                values.add(value.toString());
                quote = 0;
            } else {
                value.append(character);
            }
            index++;
        }
        if (quote != 0) {
            throw new DescriptorParseException("%s: an unbalanced quoted project path".formatted(descriptorPath));
        }
        return values;
    }
}
