/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.buildsystem;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import de.planmarshall.core.discovery.DescriptorParseException;
import de.planmarshall.core.discovery.PackageJsonParser;
import de.planmarshall.core.discovery.PackageJsonParser.PackageJsonDescriptor;

/**
 * The one check for a package that is not npm's (Domain Extensions § Commands a Project Names Itself): a lockfile of
 * {@code pnpm}, {@code yarn} or {@code bun}, a {@code pnpm-workspace.yaml}, or a {@code package.json} whose
 * {@code packageManager} field names another tool than npm. Both the command-name lookup and an npm build job ask it;
 * the job reads the working tree at the start of the job, because a plan can change it.
 * <p>
 * The check distinguishes a package that is npm's from one whose descriptor cannot be checked: an unreadable,
 * oversized or unconfined descriptor is {@link Inspection.Unchecked}, never silently npm's; a missing descriptor names
 * no other manager. A symbolic link of a descriptor is followed only when its real path stays inside the given
 * workspace root.
 *
 * @since 0.1
 */
@UtilityClass
public class OtherPackageManager {

    /** The tool name of the package manager this runtime runs. */
    public static final String NPM = "npm";

    private static final String PNPM = "pnpm";

    private static final long MAX_PACKAGE_JSON_BYTES = 1024L * 1024L;

    private static final String PACKAGE_JSON = "package.json";

    private static final String PNPM_WORKSPACE = "pnpm-workspace.yaml";

    private static final String WORKSPACE_ROOT = "workspaceRoot";

    private static final String PACKAGES = "packages";

    private static final String NOT_VALID_JSON = "package.json is not valid JSON";

    private static final String OTHER_MANAGER = "another package manager";

    private static final int MAX_MANAGER_FIELD_LENGTH = 512;

    private static final int MAX_PACKAGE_NAME_LENGTH = 214;

    private static final int MAX_VERSION_LENGTH = 256;

    private static final Pattern PACKAGE_NAME =
            Pattern.compile("(@[a-z0-9][a-z0-9._-]*/)?[a-z0-9][a-z0-9._-]*");

    private static final Pattern VERSION = Pattern.compile("[0-9A-Za-z][0-9A-Za-z.+_/=-]*");

    private static final int MAX_WORKSPACE_PATTERN_LENGTH = 1024;

    private static final int MAX_BRACE_GROUPS = 16;

    private static final int MAX_PATTERN_EXPANSIONS = 256;

    private static final int MAX_TOTAL_PATTERN_EXPANSIONS = 512;

    private static final int MAX_WORKSPACE_PATTERNS = 64;

    private static final int MAX_REASON_TEXT = 64;

    /** The segment of a pattern that names the directory it stands in. */
    private static final String CURRENT = ".";

    private enum WorkspaceMatch {
        MATCHED, NOT_MATCHED, UNKNOWN_FORM, TOO_LARGE
    }

    /** Whose patterns are read: the two differ in a leading slash, a backslash and repeated marks. */
    private enum PatternRules {
        NPM, PNPM
    }

    private static final List<Map.Entry<String, String>> LOCKFILES = List.of(
            Map.entry("pnpm-lock.yaml", PNPM),
            Map.entry("yarn.lock", "yarn"),
            Map.entry("bun.lock", "bun"),
            Map.entry("bun.lockb", "bun"));

    /**
     * What the package-manager check found for a package directory.
     *
     * @since 0.1
     */
    public sealed interface Inspection permits Inspection.Npm, Inspection.Other, Inspection.Unchecked {

        /** The package directory is npm's or names no other manager. */
        record Npm() implements Inspection {
        }

        /**
         * The package directory names another package manager.
         *
         * @param manager the package manager's name
         * @since 0.1
         */
        record Other(String manager) implements Inspection {

            /**
             * @throws NullPointerException if the manager is {@code null}
             */
            public Other {
                Objects.requireNonNull(manager, "manager");
            }
        }

        /**
         * The check could not complete, so the package cannot be taken for npm's.
         *
         * @param reason why the check could not complete
         * @since 0.1
         */
        record Unchecked(String reason) implements Inspection {

            /**
             * @throws NullPointerException if the reason is {@code null}
             */
            public Unchecked {
                Objects.requireNonNull(reason, "reason");
            }
        }
    }

    private sealed interface DescriptorRead permits DescriptorRead.Missing, DescriptorRead.Unchecked,
            DescriptorRead.Read {

        record Missing() implements DescriptorRead {
        }

        record Unchecked(String reason) implements DescriptorRead {
        }

        record Read(PackageJsonDescriptor descriptor) implements DescriptorRead {
        }
    }

    private sealed interface PnpmWorkspaceRead permits PnpmWorkspaceRead.Blank, PnpmWorkspaceRead.Unchecked,
            PnpmWorkspaceRead.Read {

        record Blank() implements PnpmWorkspaceRead {
        }

        record Unchecked(String reason) implements PnpmWorkspaceRead {
        }

        record Read(List<String> packages) implements PnpmWorkspaceRead {
        }
    }

    private sealed interface Owner permits Owner.Found, Owner.Pnpm, Owner.Missing, Owner.Unchecked {

        record Found(Path directory) implements Owner {
        }

        record Pnpm() implements Owner {
        }

        record Missing() implements Owner {
        }

        record Unchecked(String reason) implements Owner {
        }
    }

    /**
     * Answers what the package directory names, confining a descriptor symbolic link to that directory.
     *
     * @param packageRoot the directory of the package
     * @return what the check found
     */
    public static Inspection inspect(Path packageRoot) {
        Objects.requireNonNull(packageRoot, "packageRoot");
        return inspect(packageRoot, packageRoot);
    }

    /**
     * Answers what the package directory names, confining a descriptor symbolic link to the workspace root.
     *
     * @param packageDirectory the directory of the package
     * @param workspaceRoot    the root the descriptor's real path must lie in
     * @return what the check found
     */
    public static Inspection inspect(Path packageDirectory, Path workspaceRoot) {
        Objects.requireNonNull(packageDirectory, "packageDirectory");
        Objects.requireNonNull(workspaceRoot, WORKSPACE_ROOT);
        for (var lockfile : LOCKFILES) {
            var candidate = packageDirectory.resolve(lockfile.getKey());
            if (present(candidate) && !Files.isDirectory(candidate, LinkOption.NOFOLLOW_LINKS)) {
                return new Inspection.Other(lockfile.getValue());
            }
        }
        var pnpmWorkspace = packageDirectory.resolve(PNPM_WORKSPACE);
        if (present(pnpmWorkspace)) {
            var workspace = readPnpmWorkspace(pnpmWorkspace, workspaceRoot);
            if (workspace instanceof PnpmWorkspaceRead.Unchecked(var reason)) {
                return new Inspection.Unchecked(reason);
            }
            if (workspace instanceof PnpmWorkspaceRead.Read) {
                return new Inspection.Other(PNPM);
            }
        }
        return switch (readPackageJson(packageDirectory, workspaceRoot)) {
            case DescriptorRead.Missing _ -> new Inspection.Npm();
            case DescriptorRead.Unchecked(String reason) -> new Inspection.Unchecked(reason);
            case DescriptorRead.Read(var descriptor) -> declaredManager(descriptor);
        };
    }

    private static PnpmWorkspaceRead readPnpmWorkspace(Path workspaceFile, Path boundary) {
        try {
            if (!Files.isRegularFile(workspaceFile)) {
                return new PnpmWorkspaceRead.Unchecked("pnpm-workspace.yaml is not a regular file");
            }
            var real = workspaceFile.toRealPath();
            var root = boundary.toAbsolutePath().normalize().toRealPath();
            if (!real.startsWith(root)) {
                return new PnpmWorkspaceRead.Unchecked("pnpm-workspace.yaml resolves outside the workspace");
            }
            var bytes = readBounded(real);
            if (bytes.length > MAX_PACKAGE_JSON_BYTES) {
                return new PnpmWorkspaceRead.Unchecked("pnpm-workspace.yaml is larger than 1 MiB");
            }
            var yaml = new String(bytes, StandardCharsets.UTF_8);
            return yaml.isBlank() ? new PnpmWorkspaceRead.Blank() : parsePnpmWorkspace(yaml);
        } catch (IOException _) {
            return new PnpmWorkspaceRead.Unchecked("pnpm-workspace.yaml cannot be read");
        }
    }

    /**
     * The reader casts and indexes what the file holds: {@code !!map x} ends in a class cast and {@code !!int ''} in an
     * index error, and it names no closed set of them. None may leave the check, which every start of a tree asks.
     */
    private static PnpmWorkspaceRead parsePnpmWorkspace(String yaml) {
        Object loaded;
        try {
            loaded = new Yaml(new SafeConstructor(yamlOptions())).load(yaml);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException _) {
            return new PnpmWorkspaceRead.Unchecked("pnpm-workspace.yaml is not valid YAML");
        }
        if (!(loaded instanceof Map<?, ?> mapping)) {
            return new PnpmWorkspaceRead.Unchecked("pnpm-workspace.yaml is not a mapping");
        }
        if (!mapping.containsKey(PACKAGES)) {
            return new PnpmWorkspaceRead.Read(List.of());
        }
        if (!(mapping.get(PACKAGES) instanceof List<?> packages)
                || !packages.stream().allMatch(String.class::isInstance)) {
            return new PnpmWorkspaceRead.Unchecked("pnpm-workspace.yaml packages is not a list of strings");
        }
        return new PnpmWorkspaceRead.Read(packages.stream().map(String.class::cast).toList());
    }

    private static byte[] readBounded(Path file) throws IOException {
        try (var stream = Files.newInputStream(file)) {
            return stream.readNBytes((int) MAX_PACKAGE_JSON_BYTES + 1);
        }
    }

    private static LoaderOptions yamlOptions() {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(0);
        options.setAllowRecursiveKeys(false);
        options.setCodePointLimit((int) MAX_PACKAGE_JSON_BYTES);
        return options;
    }

    /**
     * Resolves npm's effective package directory inside the workspace root: starting at the working directory, it walks
     * up to the nearest directory holding a {@code package.json}, a {@code pnpm-workspace.yaml} that is not blank or a
     * lockfile of another manager, and never past the workspace root. A declared workspace member resolves to the
     * ancestor workspace that owns it, while a subpackage with its own descriptor and no owning workspace keeps its own
     * manager.
     *
     * @param workingDirectory the directory the job runs in
     * @param workspaceRoot    the root the walk stops at
     * @return what the check of the effective package directory found
     */
    public static Inspection inspectInWorkspace(Path workingDirectory, Path workspaceRoot) {
        Objects.requireNonNull(workingDirectory, "workingDirectory");
        Objects.requireNonNull(workspaceRoot, WORKSPACE_ROOT);
        var directory = realOrNormalized(workingDirectory);
        var boundary = realOrNormalized(workspaceRoot);
        while (true) {
            if (hasPackageIndicator(directory)) {
                var inspection = inspectPackage(directory, boundary);
                if (!(inspection instanceof Inspection.Npm) || present(directory.resolve(PACKAGE_JSON))) {
                    return inspection;
                }
            }
            if (directory.equals(boundary) || directory.getParent() == null || !directory.startsWith(boundary)) {
                return new Inspection.Npm();
            }
            directory = directory.getParent();
        }
    }

    private static Inspection inspectPackage(Path directory, Path boundary) {
        var member = inspect(directory, boundary);
        if (member instanceof Inspection.Npm && present(directory.resolve(PACKAGE_JSON))) {
            return switch (workspaceOwner(directory, boundary)) {
                case Owner.Found(var owner) -> inspect(owner, boundary);
                case Owner.Pnpm _ -> new Inspection.Other(PNPM);
                case Owner.Unchecked(var reason) -> new Inspection.Unchecked(reason);
                case Owner.Missing _ -> member;
            };
        }
        return member;
    }

    private static Owner workspaceOwner(Path member, Path boundary) {
        var current = member.getParent();
        while (current != null && (current.equals(boundary) || current.startsWith(boundary))) {
            var packageJsonOwner = ownerFromPackageJson(member, current, boundary);
            if (!(packageJsonOwner instanceof Owner.Missing)) {
                return packageJsonOwner;
            }
            var pnpmOwner = ownerFromPnpmWorkspace(member, current, boundary);
            if (!(pnpmOwner instanceof Owner.Missing)) {
                return pnpmOwner;
            }
            current = current.equals(boundary) ? null : current.getParent();
        }
        return new Owner.Missing();
    }

    private static Owner ownerFromPackageJson(Path member, Path owner, Path boundary) {
        return switch (readPackageJson(owner, boundary)) {
            case DescriptorRead.Missing _ -> new Owner.Missing();
            case DescriptorRead.Unchecked(String reason) -> new Owner.Unchecked(reason);
            case DescriptorRead.Read(var descriptor) -> switch (
                    matchesWorkspace(member, owner, descriptor.workspaces(), PatternRules.NPM)) {
                case MATCHED -> new Owner.Found(owner);
                case NOT_MATCHED -> new Owner.Missing();
                case UNKNOWN_FORM -> undecidedOwner(owner, boundary, "package.json workspace pattern cannot be checked");
                case TOO_LARGE ->
                    undecidedOwner(owner, boundary, "package.json workspace pattern is too complex to check");
            };
        };
    }

    /** Whether the member is the owner's stays open: an npm owner decides nothing, and the walk goes on above it. */
    private static Owner undecidedOwner(Path owner, Path boundary, String undecided) {
        return switch (inspect(owner, boundary)) {
            case Inspection.Npm _ -> new Owner.Missing();
            case Inspection.Other _ -> new Owner.Unchecked(undecided);
            case Inspection.Unchecked(var reason) -> new Owner.Unchecked(reason);
        };
    }

    private static Owner ownerFromPnpmWorkspace(Path member, Path owner, Path boundary) {
        var workspaceFile = owner.resolve(PNPM_WORKSPACE);
        if (!present(workspaceFile)) {
            return new Owner.Missing();
        }
        return switch (readPnpmWorkspace(workspaceFile, boundary)) {
            case PnpmWorkspaceRead.Blank _ -> new Owner.Missing();
            case PnpmWorkspaceRead.Unchecked(var reason) -> new Owner.Unchecked(reason);
            case PnpmWorkspaceRead.Read(var packages) -> switch (
                    matchesWorkspace(member, owner, packages, PatternRules.PNPM)) {
                case MATCHED -> new Owner.Pnpm();
                case NOT_MATCHED -> new Owner.Missing();
                case UNKNOWN_FORM -> new Owner.Unchecked("pnpm-workspace.yaml workspace pattern cannot be checked");
                case TOO_LARGE ->
                    new Owner.Unchecked("pnpm-workspace.yaml workspace pattern is too complex to check");
            };
        };
    }

    private static DescriptorRead readPackageJson(Path directory, Path boundary) {
        var packageJson = directory.resolve(PACKAGE_JSON);
        if (!present(packageJson)) {
            return new DescriptorRead.Missing();
        }
        try {
            if (!Files.isRegularFile(packageJson)) {
                return new DescriptorRead.Unchecked("package.json is not a regular file");
            }
            var real = packageJson.toRealPath();
            var root = boundary.toAbsolutePath().normalize().toRealPath();
            if (!real.startsWith(root)) {
                return new DescriptorRead.Unchecked("package.json resolves outside the workspace");
            }
            var bytes = readBounded(real);
            if (bytes.length > MAX_PACKAGE_JSON_BYTES) {
                return new DescriptorRead.Unchecked("package.json is larger than 1 MiB");
            }
            return new DescriptorRead.Read(PackageJsonParser.parse(bytes, PACKAGE_JSON));
        } catch (IOException _) {
            return new DescriptorRead.Unchecked("package.json cannot be read");
        } catch (DescriptorParseException e) {
            return new DescriptorRead.Unchecked(descriptorReason(e));
        } catch (IllegalArgumentException _) {
            return new DescriptorRead.Unchecked(NOT_VALID_JSON);
        }
    }

    private static String descriptorReason(DescriptorParseException exception) {
        var prefix = PACKAGE_JSON + ": ";
        var message = exception.getMessage();
        if (message == null || !message.startsWith(prefix)) {
            return NOT_VALID_JSON;
        }
        var detail = message.substring(prefix.length());
        var duplicatePrefix = "member '";
        var duplicateSuffix = "' occurs twice";
        if (detail.startsWith(duplicatePrefix) && detail.endsWith(duplicateSuffix)) {
            var name = detail.substring(duplicatePrefix.length(), detail.length() - duplicateSuffix.length());
            return "package.json: member '" + boundedText(name) + "' occurs twice";
        }
        if (detail.startsWith("a number is too large")) {
            return "package.json has a number that is too large to read";
        }
        if ("the document is not a JSON object".equals(detail)) {
            return "package.json is not a JSON object";
        }
        if ("the document is empty".equals(detail)) {
            return "package.json is empty";
        }
        if ("content after the document".equals(detail)) {
            return "package.json has content after the document";
        }
        if (detail.startsWith("nested deeper than")) {
            return "package.json is nested too deeply";
        }
        return NOT_VALID_JSON;
    }

    private static String boundedText(String text) {
        var limit = Math.min(text.length(), MAX_REASON_TEXT);
        var bounded = new StringBuilder(limit + 3);
        for (var index = 0; index < limit; index++) {
            var character = text.charAt(index);
            bounded.append(unsafeReasonCharacter(character) ? '?' : character);
        }
        if (text.length() > MAX_REASON_TEXT) {
            bounded.append("...");
        }
        return bounded.toString();
    }

    private static boolean unsafeReasonCharacter(char character) {
        var type = Character.getType(character);
        return Character.isISOControl(character) || type == Character.FORMAT || type == Character.LINE_SEPARATOR
                || type == Character.PARAGRAPH_SEPARATOR;
    }

    private static Inspection declaredManager(PackageJsonDescriptor descriptor) {
        var field = descriptor.packageManager();
        if (field == null || field.isBlank()) {
            return new Inspection.Npm();
        }
        var declared = field.trim();
        var separator = declared.startsWith("@") ? declared.indexOf('@', 1) : declared.indexOf('@');
        var name = separator < 0 ? declared : declared.substring(0, separator);
        if (NPM.equals(name)) {
            return new Inspection.Npm();
        }
        var version = separator < 0 ? null : declared.substring(separator + 1);
        if (declared.length() > MAX_MANAGER_FIELD_LENGTH || !validManagerName(name)
                || version != null && !validVersion(version)) {
            return new Inspection.Other(OTHER_MANAGER);
        }
        return new Inspection.Other(name);
    }

    private static boolean validManagerName(String name) {
        return !name.isEmpty() && name.length() <= MAX_PACKAGE_NAME_LENGTH
                && PACKAGE_NAME.matcher(name).matches();
    }

    private static boolean validVersion(String version) {
        return !version.isEmpty() && version.length() <= MAX_VERSION_LENGTH && VERSION.matcher(version).matches();
    }

    private static WorkspaceMatch matchesWorkspace(Path member, Path owner, List<String> globs, PatternRules rules) {
        var relative = owner.relativize(member);
        if (rules == PatternRules.PNPM && globs.size() > MAX_WORKSPACE_PATTERNS) {
            return WorkspaceMatch.TOO_LARGE;
        }
        var path = new ArrayList<String>();
        relative.forEach(part -> path.add(part.toString()));
        var matched = false;
        var expansionBudget = new int[]{MAX_TOTAL_PATTERN_EXPANSIONS};
        for (var raw : globs) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            var pattern = raw.strip();
            var marks = exclamationMarks(pattern);
            if (rules == PatternRules.PNPM && marks > 1) {
                return WorkspaceMatch.UNKNOWN_FORM;
            }
            var excluded = marks % 2 == 1;
            var outcome = matchPattern(pattern.substring(marks), path, expansionBudget, rules);
            if (outcome == WorkspaceMatch.UNKNOWN_FORM || outcome == WorkspaceMatch.TOO_LARGE) {
                return outcome;
            }
            if (outcome == WorkspaceMatch.MATCHED) {
                matched = !excluded;
            }
        }
        return matched ? WorkspaceMatch.MATCHED : WorkspaceMatch.NOT_MATCHED;
    }

    /** As npm reads them, an odd number of leading marks excludes and an even one does not. */
    private static int exclamationMarks(String pattern) {
        var count = 0;
        while (count < pattern.length() && pattern.charAt(count) == '!') {
            count++;
        }
        return count;
    }

    private static WorkspaceMatch matchPattern(String pattern, List<String> path, int[] expansionBudget,
            PatternRules rules) {
        if (pattern.length() > MAX_WORKSPACE_PATTERN_LENGTH) {
            return WorkspaceMatch.TOO_LARGE;
        }
        if (rules == PatternRules.PNPM && pattern.indexOf('\\') >= 0) {
            return WorkspaceMatch.UNKNOWN_FORM;
        }
        var normalized = normalizeGlob(pattern, rules);
        if (normalized.isEmpty()) {
            return WorkspaceMatch.NOT_MATCHED;
        }
        if (braceGroups(normalized) > MAX_BRACE_GROUPS) {
            return WorkspaceMatch.TOO_LARGE;
        }
        if (hasUnknownForm(normalized)) {
            return WorkspaceMatch.UNKNOWN_FORM;
        }
        return matchesPattern(normalized, path, expansionBudget, rules);
    }

    private static int braceGroups(String pattern) {
        var count = 0;
        for (var index = 0; index < pattern.length(); index++) {
            if (pattern.charAt(index) == '{') {
                count++;
            }
        }
        return count;
    }

    private static boolean hasUnknownForm(String pattern) {
        for (var index = 0; index < pattern.length(); index++) {
            var character = pattern.charAt(index);
            if (character == '[' || character == ']' || character == '(' || character == ')'
                    || character == '|') {
                return true;
            }
            if (character == '{' && isGroupWithoutChoice(pattern, index)) {
                return true;
            }
        }
        return false;
    }

    /** A range {@code {1..3}}, or a group such as {@code {web}}, which the readers of both managers take literally. */
    private static boolean isGroupWithoutChoice(String pattern, int open) {
        var separators = new ArrayList<Integer>();
        return braceEnd(pattern, open, separators) >= 0 && separators.isEmpty();
    }

    private static String normalizeGlob(String raw, PatternRules rules) {
        var normalized = raw.replace('\\', '/');
        while (normalized.startsWith("./") || rules == PatternRules.NPM && normalized.startsWith("/")) {
            normalized = normalized.substring(normalized.indexOf('/') + 1);
        }
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private static WorkspaceMatch matchesPattern(String pattern, List<String> path, int[] expansionBudget,
            PatternRules rules) {
        if (pattern.indexOf('{') < 0) {
            return matchesExpanded(pattern, path, rules);
        }
        if (expansionBudget[0] <= 0) {
            return WorkspaceMatch.TOO_LARGE;
        }
        var limit = Math.min(MAX_PATTERN_EXPANSIONS, expansionBudget[0]);
        var expansions = expandBraces(pattern, limit);
        if (expansions.isEmpty()) {
            return WorkspaceMatch.TOO_LARGE;
        }
        expansionBudget[0] -= expansions.get().size();
        var outcomes = expansions.get().stream().map(expanded -> matchesExpanded(expanded, path, rules)).toList();
        if (outcomes.contains(WorkspaceMatch.MATCHED)) {
            return WorkspaceMatch.MATCHED;
        }
        return outcomes.contains(WorkspaceMatch.UNKNOWN_FORM) ? WorkspaceMatch.UNKNOWN_FORM
                : WorkspaceMatch.NOT_MATCHED;
    }

    private static WorkspaceMatch matchesExpanded(String pattern, List<String> path, PatternRules rules) {
        return segments(pattern, rules)
                .map(segments -> matchesSegments(segments, path) ? WorkspaceMatch.MATCHED : WorkspaceMatch.NOT_MATCHED)
                .orElse(WorkspaceMatch.UNKNOWN_FORM);
    }

    /**
     * npm drops an empty segment and a {@code .}; how pnpm reads them is not known here, except for the {@code .} that
     * names its root alone.
     *
     * @return the segments of a pattern without braces; empty for a form the check does not know
     */
    private static Optional<List<String>> segments(String pattern, PatternRules rules) {
        if (CURRENT.equals(pattern)) {
            return Optional.of(List.of());
        }
        var parts = List.of(pattern.split("/", -1));
        var dropped = parts.contains("") || parts.contains(CURRENT);
        if (parts.getFirst().isEmpty() || parts.contains("..") || rules == PatternRules.PNPM && dropped) {
            return Optional.empty();
        }
        return Optional.of(parts.stream().filter(part -> !part.isEmpty() && !CURRENT.equals(part)).toList());
    }

    private static boolean matchesSegments(List<String> pattern, List<String> path) {
        var matched = new boolean[pattern.size() + 1][path.size() + 1];
        matched[pattern.size()][path.size()] = true;
        for (var p = pattern.size() - 1; p >= 0; p--) {
            if ("**".equals(pattern.get(p))) {
                for (var s = path.size(); s >= 0; s--) {
                    matched[p][s] = matched[p + 1][s] || s < path.size() && matched[p][s + 1];
                }
            } else {
                for (var s = path.size() - 1; s >= 0; s--) {
                    matched[p][s] = matched[p + 1][s + 1] && matchesSegment(pattern.get(p), path.get(s));
                }
            }
        }
        return matched[0][0];
    }

    private static boolean matchesSegment(String glob, String text) {
        var matched = new boolean[glob.length() + 1][text.length() + 1];
        matched[glob.length()][text.length()] = true;
        for (var g = glob.length() - 1; g >= 0; g--) {
            var character = glob.charAt(g);
            switch (character) {
                case '*' -> fillStarRow(matched, g, text.length());
                case '?' -> fillCharacterRow(matched, g, text, '?');
                default -> fillCharacterRow(matched, g, text, character);
            }
        }
        return matched[0][0];
    }

    private static void fillStarRow(boolean[][] matched, int row, int textLength) {
        for (var t = textLength; t >= 0; t--) {
            matched[row][t] = matched[row + 1][t] || t < textLength && matched[row][t + 1];
        }
    }

    private static void fillCharacterRow(boolean[][] matched, int row, String text, char expected) {
        for (var t = text.length() - 1; t >= 0; t--) {
            matched[row][t] = (expected == '?' || text.charAt(t) == expected) && matched[row + 1][t + 1];
        }
    }

    private static Optional<List<String>> expandBraces(String pattern, int limit) {
        var result = new ArrayList<String>();
        return expand(pattern, result, limit) ? Optional.of(result) : Optional.empty();
    }

    private static boolean expand(String pattern, List<String> result, int limit) {
        var open = pattern.indexOf('{');
        if (open < 0) {
            return addWithinLimit(pattern, result, limit);
        }
        var separators = new ArrayList<Integer>();
        var close = braceEnd(pattern, open, separators);
        if (close < 0) {
            return addWithinLimit(pattern, result, limit);
        }
        var starts = new ArrayList<Integer>();
        starts.add(open);
        starts.addAll(separators);
        var ends = new ArrayList<Integer>();
        ends.addAll(separators);
        ends.add(close);
        for (var index = 0; index < starts.size(); index++) {
            var option = pattern.substring(starts.get(index) + 1, ends.get(index));
            if (!expand(pattern.substring(0, open) + option + pattern.substring(close + 1), result, limit)) {
                return false;
            }
        }
        return true;
    }

    private static int braceEnd(String pattern, int open, List<Integer> separators) {
        var depth = 0;
        for (var index = open; index < pattern.length(); index++) {
            var character = pattern.charAt(index);
            if (character == '{') {
                depth++;
            } else if (character == '}') {
                depth--;
                if (depth == 0) {
                    return index;
                }
            } else if (character == ',' && depth == 1) {
                separators.add(index);
            }
        }
        return -1;
    }

    private static boolean addWithinLimit(String pattern, List<String> result, int limit) {
        if (result.size() >= limit) {
            return false;
        }
        result.add(pattern);
        return true;
    }

    private static boolean hasPackageIndicator(Path directory) {
        if (present(directory.resolve(PACKAGE_JSON))) {
            return true;
        }
        if (present(directory.resolve(PNPM_WORKSPACE))) {
            return true;
        }
        for (var lockfile : LOCKFILES) {
            var candidate = directory.resolve(lockfile.getKey());
            if (present(candidate) && !Files.isDirectory(candidate, LinkOption.NOFOLLOW_LINKS)) {
                return true;
            }
        }
        return false;
    }

    private static boolean present(Path path) {
        return Files.exists(path, LinkOption.NOFOLLOW_LINKS) || Files.isSymbolicLink(path);
    }

    private static Path realOrNormalized(Path path) {
        try {
            return path.toAbsolutePath().normalize().toRealPath();
        } catch (IOException _) {
            return path.toAbsolutePath().normalize();
        }
    }
}
