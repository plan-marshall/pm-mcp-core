/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.store.EntryId;

/**
 * The onboarding entries the startup recovery runs over ({@link ProjectRecovery}; doc/specification/runtime-lifecycle/
 * 01-startup-recovery-drain.adoc, Per-Project Recovery; doc/specification/filesystem-layout/02-machine-runtime.adoc,
 * Machine Scope &amp; Onboarding Entries). An entry's home is {@code onboardings/<entry_id>/}; the listing names only
 * directories whose name is an {@link EntryId}, so a file, another identifier or another name below
 * {@code onboardings/} — including the reserved {@code locks/} directory — is never an entry ({@link #of(Path)}).
 * <p>
 * The population is read on each trigger, as {@link EnrolledProjects} is, so a new entry is recovered by the next
 * pass.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface OnboardingEntries {

    /**
     * @param base the base directory of the runtime, which holds {@code onboardings/}
     * @return the onboarding entry source; its {@link #entryIds()} names the entries below {@code onboardings/} in
     *         name order
     * @throws NullPointerException if the base is {@code null}
     */
    static OnboardingEntries of(Path base) {
        Objects.requireNonNull(base, "base");
        var root = base.toAbsolutePath().normalize().resolve("onboardings");
        return () -> {
            BasicFileAttributes attributes;
            try {
                attributes = Files.readAttributes(root, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            } catch (NoSuchFileException _) {
                return List.of();
            } catch (IOException e) {
                throw new UncheckedIOException("Onboarding entries cannot be read: " + root, e);
            }
            if (!attributes.isDirectory()) {
                return List.of();
            }
            try (var entries = Files.list(root)) {
                return entries.filter(entry -> Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS))
                        .map(entry -> entry.getFileName().toString())
                        .filter(name -> EntryId.parse(name).isPresent())
                        .sorted().toList();
            } catch (NoSuchFileException _) {
                return List.of();
            } catch (IOException e) {
                throw new UncheckedIOException("Onboarding entries cannot be listed: " + root, e);
            }
        };
    }

    /**
     * @return the ids of the onboarding entries, each once
     */
    List<String> entryIds();
}
