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

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The pure helper that relativises a diagnostic's path and message to the worktree root before it is fingerprinted (Job
 * Runtime § Gate Honesty Verification, item 4, Baseline Verdict).
 * <p>
 * A failure on the base is fingerprinted in the baseline worktree, whose absolute root differs from the plan worktree's;
 * the Maven and Gradle parsers print a diagnostic's absolute file path in both {@code file} and its message. This
 * helper rewrites an absolute file path that lies under the worktree root to its root-relative form in both places, and
 * every occurrence of the worktree root with a path boundary in the message is relativised as well — a file-less
 * diagnostic included, so one failure read in two worktrees gives one {@link FailureFingerprint}. A path outside the
 * root (including one that merely contains the root as a substring or a root-prefixed sibling such as
 * {@code /work/plan-x} beside {@code /work/plan}) is kept absolute and the result's {@code pathOutsideRoot} says so. An
 * absolute path that cannot be normalised (for instance one carrying a NUL character) is kept verbatim and reported
 * outside the root. A relative file path is left verbatim as it is. The helper takes values alone and touches no file
 * system.
 *
 * @since 0.1
 */
@UtilityClass
public class DiagnosticPaths {

    /**
     * The result of relativising one diagnostic.
     *
     * @param diagnostic     the diagnostic with its path and message relative to the root when the path lay under it,
     *                       otherwise the input unchanged
     * @param pathOutsideRoot whether the diagnostic named a file outside the worktree root (kept absolute)
     * @since 0.1
     */
    public record Relativized(Diagnostic diagnostic, boolean pathOutsideRoot) {

        /** @throws NullPointerException if the diagnostic is {@code null} */
        public Relativized {
            Objects.requireNonNull(diagnostic, "diagnostic");
        }
    }

    /**
     * Relativises a diagnostic against the worktree root.
     *
     * @param diagnostic   the diagnostic to relativise
     * @param worktreeRoot the root of the worktree the diagnostic was read in
     * @return the relativised diagnostic and whether a named path lay outside the root
     */
    public static Relativized relativize(Diagnostic diagnostic, Path worktreeRoot) {
        Objects.requireNonNull(diagnostic, "diagnostic");
        Objects.requireNonNull(worktreeRoot, "worktreeRoot");
        String root = rootOf(worktreeRoot);
        @Nullable String file = diagnostic.file();
        if (file == null) {
            return rewritten(diagnostic, null, relativizeMessage(diagnostic.message(), root, null, null), false);
        }
        String rawFile = slashes(file);
        if (!isAbsolute(rawFile)) {
            return rewritten(diagnostic, file,
                    relativizeMessage(diagnostic.message(), root, file, file), false);
        }
        String normalizedFile;
        try {
            normalizedFile = Path.of(rawFile).normalize().toString().replace('\\', '/');
        } catch (InvalidPathException _) {
            return new Relativized(diagnostic, true);
        }
        if (root.isEmpty() || !isAbsolute(root)) {
            return rewritten(diagnostic, file,
                    relativizeMessage(diagnostic.message(), root, file, null), true);
        }
        String prefix = "/".equals(root) ? "/" : root + "/";
        if (!normalizedFile.startsWith(prefix) || normalizedFile.length() == prefix.length()) {
            return rewritten(diagnostic, file,
                    relativizeMessage(diagnostic.message(), root, file, null), true);
        }
        String relative = normalizedFile.substring(prefix.length());
        return rewritten(diagnostic, relative,
                relativizeMessage(diagnostic.message(), root, file, relative), false);
    }

    private static boolean isAbsolute(String rawFile) {
        return rawFile.startsWith("/") || rawFile.matches("^[A-Za-z]:/.*");
    }

    private static Relativized rewritten(Diagnostic diagnostic, @Nullable String file, String message,
            boolean outsideRoot) {
        if (Objects.equals(file, diagnostic.file()) && message.equals(diagnostic.message())) {
            return new Relativized(diagnostic, outsideRoot);
        }
        var rewritten = new Diagnostic(file, diagnostic.line(), diagnostic.column(), message,
                diagnostic.category(), diagnostic.severity(), diagnostic.stackTrace());
        return new Relativized(rewritten, outsideRoot);
    }

    private static String rootOf(Path worktreeRoot) {
        String root = slashes(worktreeRoot.normalize().toString());
        while (root.length() > 1 && root.endsWith("/")) {
            root = root.substring(0, root.length() - 1);
        }
        return root;
    }

    private static String relativizeMessage(String message, String root, @Nullable String originalFile,
            @Nullable String rewrittenFile) {
        String result = message;
        if (originalFile != null && rewrittenFile != null) {
            if (result.contains(originalFile)) {
                result = result.replace(originalFile, rewrittenFile);
            }
            String normalizedFile = slashes(originalFile);
            if (!normalizedFile.equals(originalFile) && result.contains(normalizedFile)) {
                result = result.replace(normalizedFile, rewrittenFile);
            }
        }
        result = replaceRootOccurrences(result, root, root);
        if (root.length() > 1 && !root.contains("\\")) {
            result = replaceRootOccurrences(result, root.replace('/', '\\'), root);
        }
        return result;
    }

    private static String replaceRootOccurrences(String message, String searchRoot, String comparisonRoot) {
        if (searchRoot.isEmpty()) {
            return message;
        }
        int[] nextDoubleQuote = nextQuote(message, '"');
        int[] nextSingleQuote = nextQuote(message, '\'');
        var result = new StringBuilder(message.length());
        int index = 0;
        while (index < message.length()) {
            int found = message.indexOf(searchRoot, index);
            if (found < 0) {
                result.append(message, index, message.length());
                break;
            }
            int tokenStart = found;
            while (tokenStart > index && !isTokenDelimiter(message.charAt(tokenStart - 1))) {
                tokenStart--;
            }
            int tokenEnd = found + searchRoot.length();
            int closing = closingQuote(message, tokenStart, tokenEnd, nextDoubleQuote, nextSingleQuote);
            if (closing >= 0) {
                tokenEnd = closing;
            } else {
                while (tokenEnd < message.length() && !isTokenDelimiter(message.charAt(tokenEnd))) {
                    tokenEnd++;
                }
            }
            result.append(message, index, tokenStart);
            appendRelativisedToken(result, message.substring(tokenStart, tokenEnd), comparisonRoot);
            index = tokenEnd;
        }
        return result.toString();
    }

    private static int[] nextQuote(String message, char quote) {
        int[] next = new int[message.length() + 1];
        int nearest = -1;
        next[message.length()] = -1;
        for (int index = message.length() - 1; index >= 0; index--) {
            if (message.charAt(index) == quote) {
                nearest = index;
            }
            next[index] = nearest;
        }
        return next;
    }

    private static int closingQuote(String message, int tokenStart, int tokenEnd, int[] nextDoubleQuote,
            int[] nextSingleQuote) {
        if (tokenStart == 0) {
            return -1;
        }
        char opening = message.charAt(tokenStart - 1);
        if (opening == '"') {
            return nextDoubleQuote[tokenEnd];
        }
        if (opening == '\'') {
            return nextSingleQuote[tokenEnd];
        }
        return -1;
    }

    private static void appendRelativisedToken(StringBuilder result, String token, String root) {
        int pathStart = pathStart(token);
        if (pathStart >= token.length()) {
            result.append(token);
            return;
        }
        result.append(token, 0, pathStart);
        String path = token.substring(pathStart);
        Optional<String> relative = relativeToRoot(path, root);
        result.append(relative.orElse(path));
    }

    private static int pathStart(String token) {
        int filePath = filePathStart(token, 0);
        if (filePath >= 0) {
            return filePath;
        }
        if (looksAbsolute(token, 0)) {
            return 0;
        }
        for (int index = 0; index < token.length(); index++) {
            if (token.charAt(index) == '=') {
                int afterEquals = index + 1;
                int prefixFilePath = filePathStart(token, afterEquals);
                if (prefixFilePath >= 0) {
                    return prefixFilePath;
                }
                if (looksAbsolute(token, afterEquals)) {
                    return afterEquals;
                }
            }
        }
        return token.length();
    }

    private static int filePathStart(String token, int start) {
        if (!token.startsWith("file:", start)) {
            return -1;
        }
        int candidate = start + 5;
        return looksAbsolute(token, candidate) ? candidate : -1;
    }

    private static boolean looksAbsolute(String token, int start) {
        if (start >= token.length()) {
            return false;
        }
        char first = token.charAt(start);
        if (first == '/' || first == '\\') {
            return true;
        }
        return start + 2 < token.length() && Character.isLetter(first) && token.charAt(start + 1) == ':'
                && (token.charAt(start + 2) == '/' || token.charAt(start + 2) == '\\');
    }

    private static Optional<String> relativeToRoot(String path, String root) {
        String normalized;
        try {
            normalized = Path.of(slashes(path)).normalize().toString().replace('\\', '/');
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
        if (normalized.equals(root)) {
            return Optional.of(".");
        }
        if ("/".equals(root)) {
            return normalized.startsWith("/") && normalized.length() > 1
                    ? Optional.of(normalized.substring(1)) : Optional.empty();
        }
        String prefix = root + "/";
        return normalized.startsWith(prefix) && normalized.length() > prefix.length()
                ? Optional.of(normalized.substring(prefix.length())) : Optional.empty();
    }

    private static boolean isTokenDelimiter(char value) {
        return Character.isWhitespace(value) || value == '(' || value == ')' || value == '[' || value == ']'
                || value == '{' || value == '}' || value == '<' || value == '>' || value == '"' || value == '\'';
    }

    private static String slashes(String path) {
        return path.replace('\\', '/');
    }
}
