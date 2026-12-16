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
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.store.LockKey;

/**
 * The onboarding entries the startup recovery runs over ({@link ProjectRecovery}; doc/specification/runtime-lifecycle/
 * 01-startup-recovery-drain.adoc, Per-Project Recovery; doc/specification/filesystem-layout/02-machine-runtime.adoc,
 * Machine Scope &amp; Onboarding Entries). An entry's home is {@code onboardings/<entry_id>/}; the listing names only
 * directories whose name is an identifier and skips the reserved {@code locks/} directory, so a file or other name
 * below {@code onboardings/} is never an entry ({@link #of(Path)}).
 * <p>
 * The seam exists so the assembly can supply the entries its own entry store lists; the default lists the directories
 * on disk, which is the entry home of the specification. A bounded entry population is read on each trigger, as
 * {@link EnrolledProjects} is, so a new entry is recovered by the next pass.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface OnboardingEntries {

    /** The seam while no entry store is given: no onboarding entry exists. */
    OnboardingEntries NONE = List::of;

    /**
     * @param base the base directory of the runtime, which holds {@code onboardings/}
     * @return the onboarding entries below {@code onboardings/}, in name order
     * @throws NullPointerException if the base is {@code null}
     */
    static OnboardingEntries of(Path base) {
        Objects.requireNonNull(base, "base");
        var root = base.toAbsolutePath().normalize().resolve("onboardings");
        return () -> {
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
                return List.of();
            }
            try (var entries = Files.list(root)) {
                return entries.filter(entry -> Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS))
                        .map(entry -> entry.getFileName().toString())
                        .filter(LockKey::isIdentifier)
                        .filter(name -> !"locks".equals(name))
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
