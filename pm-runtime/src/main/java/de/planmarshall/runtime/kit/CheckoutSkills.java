/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.HarnessIntegrationTable;

/**
 * The skills of an enrolled checkout at its current commit (PM-SKILL-6; Kits § The Project's Own Skills): those of the
 * harnesses' project skill directories and of {@code .marshall/skills/}, each once, with the harnesses it belongs to and
 * the source a {@code skills-lock.json} names for it. Reading writes nothing and adopts nothing.
 * <p>
 * The checkout is repository content. A directory that leads out of it through a link is not listed; one that leads to
 * another place of the checkout is, because an installer links {@code .claude/skills/<name>} to
 * {@code .agents/skills/<name>}, and both are then one skill.
 *
 * @param checkout   the root of the checkout, absolute, with every link resolved
 * @param commit     the commit the checkout is at
 * @param skills     the skills, ordered by their path
 * @param lockDefect why the {@code skills-lock.json} could not be read, or {@code null}
 * @since 0.1
 */
@Builder
public record CheckoutSkills(Path checkout, String commit, List<CheckoutSkill> skills, @Nullable String lockDefect) {

    /** The lock of {@code npx skills} at the root of a checkout. */
    public static final String LOCK_FILE = "skills-lock.json";

    /** The project's skills for {@code PM-MCP}, which no harness reads. */
    private static final String MARSHALL_SKILLS = ".marshall/skills";

    /**
     * The skill directories of a checkout, each with the harnesses whose own project skill directory it is (Harness
     * Integration, Harness Integration Table). That a harness also reads the directory of another one is not said here.
     */
    private static final Map<String, Set<String>> DIRECTORIES = directories();

    /** One entry of a skill directory with the directory it leads to. */
    private record Entry(String name, Path real) {
    }

    /** What the entries that lead to one skill say of it. */
    private record Found(SortedSet<String> names, Set<String> harnesses) {
    }

    /** The entries of the lock by the skill's name, or why it cannot be read. */
    private record Lock(Map<String, KitImport.Entry> entries, @Nullable String defect) {

        private static Lock defective(String defect) {
            return new Lock(Map.of(), defect);
        }
    }

    /**
     * @throws NullPointerException     if the checkout, the commit or the skills are {@code null}
     * @throws IllegalArgumentException if the commit is no full commit id
     */
    public CheckoutSkills {
        Objects.requireNonNull(checkout, "checkout");
        if (!KitGrammar.COMMIT.matcher(Objects.requireNonNull(commit, "commit")).matches()) {
            throw new IllegalArgumentException("A checkout is listed at a full commit id");
        }
        skills = List.copyOf(Objects.requireNonNull(skills, "skills"));
    }

    /** @return why the {@code skills-lock.json} could not be read; empty where it was, or there is none */
    public Optional<String> lockDefectValue() {
        return Optional.ofNullable(lockDefect);
    }

    private static Map<String, Set<String>> directories() {
        var directories = new TreeMap<String, Set<String>>();
        for (var harness : HarnessIntegrationTable.HARNESSES) {
            directories.computeIfAbsent(harness.projectSkillDirectory(), _ -> new TreeSet<>()).add(harness.profile());
        }
        directories.put(MARSHALL_SKILLS, Set.of());
        return Collections.unmodifiableMap(directories);
    }

    /**
     * @param checkout the root of the checkout
     * @param commit   the commit the checkout is at
     * @return the skills
     * @throws UncheckedIOException if the checkout or one of its skill directories cannot be read
     */
    public static CheckoutSkills list(Path checkout, String commit) {
        try {
            var root = checkout.toRealPath();
            var lock = lock(root);
            var found = new TreeMap<String, Found>();
            for (var directory : DIRECTORIES.entrySet()) {
                for (var skill : skillsBelow(root, root.resolve(directory.getKey()))) {
                    var at = found.computeIfAbsent(root.relativize(skill.real()).toString()
                            .replace(File.separatorChar, '/'), _ -> new Found(new TreeSet<>(), new HashSet<>()));
                    at.names().add(skill.name());
                    at.harnesses().addAll(directory.getValue());
                }
            }
            var skills = found.entrySet().stream().map(skill -> skill(skill.getKey(), skill.getValue(), lock)).toList();
            return new CheckoutSkills(root, commit, skills, lock.defect());
        } catch (IOException e) {
            throw new UncheckedIOException("The skills of the checkout cannot be read", e);
        }
    }

    /**
     * A skill is known by the name of its entry in a skill directory, which a link can differ from the directory it leads
     * to. Of several names the directory's own one is taken, else the first; the lock may know the skill by any of them.
     */
    private static CheckoutSkill skill(String path, Found found, Lock lock) {
        var own = path.substring(path.lastIndexOf('/') + 1);
        var name = found.names().contains(own) ? own : found.names().first();
        var locked = Stream.concat(Stream.of(name), found.names().stream()).filter(lock.entries()::containsKey).findFirst()
                .map(lock.entries()::get).orElse(null);
        return new CheckoutSkill(name, path, found.harnesses(), locked);
    }

    private static List<Entry> skillsBelow(Path root, Path directory) throws IOException {
        var real = within(root, directory).filter(Files::isDirectory);
        if (real.isEmpty()) {
            return List.of();
        }
        try (var entries = Files.list(real.get())) {
            return entries.flatMap(entry -> within(root, entry).filter(skill -> !skill.equals(root) && isSkill(skill))
                    .map(skill -> new Entry(entry.getFileName().toString(), skill)).stream()).toList();
        }
    }

    private static boolean isSkill(Path directory) {
        return Files.isRegularFile(directory.resolve(KitDigests.SKILL_FILE), LinkOption.NOFOLLOW_LINKS);
    }

    /** The path with every link resolved; empty where it does not exist or lies outside of the checkout. */
    private static Optional<Path> within(Path root, Path path) {
        try {
            return Optional.of(path.toRealPath()).filter(real -> real.startsWith(root));
        } catch (IOException _) {
            return Optional.empty();
        }
    }

    /** Reads the lock; it is repository content, so whatever is wrong with it is reported and stops no listing. */
    private static Lock lock(Path root) {
        var file = root.resolve(LOCK_FILE);
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return new Lock(Map.of(), null);
        }
        var real = within(root, file).filter(Files::isRegularFile);
        if (real.isEmpty()) {
            return Lock.defective("the lock is no file of the checkout");
        }
        try (var in = Files.newInputStream(real.get())) {
            // One byte above the bound is enough for the reader to refuse the document.
            return new Lock(KitImport.skillsLock(in.readNBytes(KitImport.MAX_BYTES + 1)).entries().stream()
                    .collect(Collectors.toMap(KitImport.Entry::name, Function.identity())), null);
        } catch (IOException e) {
            return Lock.defective("the lock cannot be read: " + e.getClass().getSimpleName());
        } catch (KitRefusal refusal) {
            return Lock.defective(String.valueOf(refusal.getMessage()));
        }
    }

    /**
     * @param skill     a skill of this listing
     * @param projectId the project the checkout is enrolled for
     * @return the request the intake runs when the operator adopts the skill: an item of the project alone, from the
     *         checkout at the commit of this listing
     * @throws IllegalArgumentException if the skill is not of this listing
     * @throws KitRefusal               if the text is no project id
     */
    public KitIntakeRequest adoption(CheckoutSkill skill, String projectId) {
        if (!skills.contains(skill)) {
            throw new IllegalArgumentException("The skill is not of this listing: " + skill.name());
        }
        return KitIntakeRequest.builder().itemId(skill.name()).kind(KitItemKind.SKILL)
                .origin(KitOrigin.project(projectId)).sourceKind(KitSourceKind.CHECKOUT).location(checkout.toString())
                .subpath(skill.path()).pin(commit).build();
    }

    /**
     * Compares an adopted skill with the checkout as it is now. The item itself stays as the intake recorded it; the
     * status only tells the operator that an update would find something else.
     *
     * @param item a registered item
     * @return the status the item should have; empty where the recorded one still says it, the item is from no path of
     *         this checkout, or it cannot be used
     * @throws UncheckedIOException if the skill's directory cannot be read
     */
    public Optional<KitStatus> statusOf(KitItemRecord item) {
        var source = item.source();
        if (source.kind() != KitSourceKind.CHECKOUT || !source.location().equals(checkout.toString())
                || !item.status().usable()) {
            return Optional.empty();
        }
        return within(checkout, checkout.resolve(source.subpathValue().orElse(""))).filter(CheckoutSkills::isSkill)
                .map(directory -> statusAt(item, directory)).filter(status -> !status.equals(item.status()));
    }

    private KitStatus statusAt(KitItemRecord item, Path directory) {
        var source = item.source();
        return commit.equals(source.pin()) || sameContent(item, directory) ? KitStatus.active()
                : KitStatus.updateAvailable(new KitSource(source.kind(), source.location(), source.subpath(), commit, null));
    }

    private static boolean sameContent(KitItemRecord item, Path directory) {
        try {
            var files = KitLevelOne.read(directory);
            return files.structure().isEmpty() && files.digests().equals(item.digests());
        } catch (IOException e) {
            throw new UncheckedIOException("The skill '%s' of the checkout cannot be read".formatted(item.id()), e);
        }
    }
}
