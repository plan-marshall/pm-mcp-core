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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The read of a registered skill before it is served (Kits § The Machine Registry; Kits § Intake): it compares the
 * files in the machine skill directory with the recorded digests and applies level 1 of the running release. A refusal
 * marks the entry {@code refused} with its reason under {@code locks/kit.lock}, only while the entry still holds the
 * digests that were refused and no intake is between its registry write and its file move; an unreadable directory
 * refuses the read and writes no status, a missing directory or file counts as changed. A refused item loses the pin
 * its {@code update_available} status held.
 *
 * @since 0.1
 */
public final class KitSkillRead {

    /**
     * What the read answered: the skill with its cleaned text per file, or the refusal with its reason and findings.
     *
     * @since 0.1
     */
    public sealed interface Result permits Result.Served, Result.Refused {

        /**
         * The skill may be served.
         *
         * @param item  the recorded item
         * @param files the cleaned text per file
         * @since 0.1
         */
        record Served(KitItemRecord item, Map<String, String> files) implements Result {

            /** @throws NullPointerException if a component is {@code null} */
            public Served {
                Objects.requireNonNull(item, "item");
                files = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(files, "files")));
            }
        }

        /**
         * The read refuses the skill.
         *
         * @param reason the refusal's reason
         * @param report the findings
         * @since 0.1
         */
        record Refused(String reason, KitLevelOneReport report) implements Result {

            /** @throws NullPointerException if a component is {@code null} */
            public Refused {
                Objects.requireNonNull(reason, "reason");
                Objects.requireNonNull(report, "report");
            }
        }
    }

    private final Path base;
    private final KitRegistryStore registry;
    private final KitLevelOne levelOne;

    /**
     * @param base      the base directory of the runtime
     * @param registry  the machine's kit registry
     * @param rules     the skill rule checker
     * @param toolBounds the bounds of a server's tool
     */
    public KitSkillRead(Path base, KitRegistryStore registry, KitIntakePorts.SkillRules rules,
            KitIntakePorts.ToolBounds toolBounds) {
        this.base = Objects.requireNonNull(base, "base");
        this.registry = Objects.requireNonNull(registry, "registry");
        this.levelOne = new KitLevelOne(rules, toolBounds);
    }

    /**
     * Reads a registered skill.
     *
     * @param id the item id
     * @return the answer, or empty where the id names no registered skill
     * @throws NullPointerException if the id is {@code null}
     */
    public Optional<Result> read(String id) {
        Objects.requireNonNull(id, "id");
        var item = registry.read().registered().get(id);
        if (item == null || item.kind() != KitItemKind.SKILL) {
            return Optional.empty();
        }
        if (item.status().state() == KitStatus.State.REFUSED) {
            var reason = Objects.requireNonNull(item.status().reason());
            return Optional.of(new Result.Refused(reason, new KitLevelOneReport(List.of(
                    new KitLevelOneReport.Finding(id, reason, "refused", null)))));
        }
        var directory = KitIntakeRecorder.skillDirectory(base, id);
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) {
            var report = changed(item, Map.of());
            return Optional.of(refuse(item, report.findings().getFirst().reason(), report));
        }
        KitLevelOne.SkillFiles files;
        try {
            files = KitLevelOne.read(directory);
        } catch (IOException | UncheckedIOException _) {
            return Optional.of(new Result.Refused(KitLevelOneReport.FILE_UNREADABLE,
                    new KitLevelOneReport(List.of(new KitLevelOneReport.Finding(id,
                            KitLevelOneReport.FILE_UNREADABLE, "directory", null)))));
        }
        var currentDigests = files.digests();
        if (item.digests().keySet().stream().anyMatch(file -> !currentDigests.containsKey(file))) {
            var report = changed(item, currentDigests);
            return Optional.of(refuse(item, report.findings().getFirst().reason(), report));
        }
        var checked = levelOne.check(id, files);
        KitLevelOneReport report;
        if (checked.report().refused()) {
            report = checked.report();
        } else if (!currentDigests.equals(item.digests())) {
            report = changed(item, currentDigests);
        } else {
            return Optional.of(new Result.Served(item, checked.cleaned()));
        }
        var reason = report.findings().get(0).reason();
        return Optional.of(refuse(item, reason, report));
    }

    private Result.Refused refuse(KitItemRecord item, String reason, KitLevelOneReport report) {
        registry.refuse(item.id(), reason, entry -> stillRefusable(item, entry));
        return new Result.Refused(reason, report);
    }

    private boolean stillRefusable(KitItemRecord checked, KitItemRecord entry) {
        if (!entry.digests().equals(checked.digests())
                || KitIntakeRecorder.intakeInProgress(base, checked.id())) {
            return false;
        }
        var directory = KitIntakeRecorder.skillDirectory(base, checked.id());
        if (Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) {
            return true;
        }
        try {
            var files = KitLevelOne.read(directory);
            if (!files.digests().equals(entry.digests())) {
                return true;
            }
            return levelOne.check(checked.id(), files).report().refused();
        } catch (IOException | UncheckedIOException _) {
            return false;
        }
    }

    private static KitLevelOneReport changed(KitItemRecord item, Map<String, String> current) {
        var findings = new ArrayList<KitLevelOneReport.Finding>();
        for (var entry : item.digests().entrySet()) {
            var now = current.get(entry.getKey());
            if (now == null) {
                findings.add(new KitLevelOneReport.Finding(entry.getKey(), KitLevelOneReport.CONTENT_CHANGED,
                        "missing", null));
            } else if (!now.equals(entry.getValue())) {
                findings.add(new KitLevelOneReport.Finding(entry.getKey(), KitLevelOneReport.CONTENT_CHANGED,
                        "changed", null));
            }
        }
        for (var file : current.keySet()) {
            if (!item.digests().containsKey(file)) {
                findings.add(new KitLevelOneReport.Finding(file, KitLevelOneReport.CONTENT_CHANGED, "added", null));
            }
        }
        if (findings.isEmpty()) {
            findings.add(new KitLevelOneReport.Finding(KitDigests.SKILL_FILE, KitLevelOneReport.CONTENT_CHANGED,
                    "changed", null));
        }
        return new KitLevelOneReport(findings);
    }
}
