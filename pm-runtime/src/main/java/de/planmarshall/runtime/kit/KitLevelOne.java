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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import lombok.Builder;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Link;
import org.commonmark.parser.Parser;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.runtime.ingest.IngestionValidator;
import de.planmarshall.runtime.kit.KitLevelOneReport.Finding;

/**
 * Level 1 of the kit's intake (PM-SKILL-6, PM-SKILL-5): the deterministic check of an item before any model reads it. A
 * skill is held against the bounds of an extension skill, every file against stages 1 to 3 of the ingestion validator in
 * refusing mode and against the rule that a link stays inside the skill, and the skill against the rule checker. A
 * server's tools are held against the bounds of a tool, and two tools that map to one upstream name are refused.
 * <p>
 * A file that a stage would change is refused, so the cleaned text of an accepted file is the text that was read, and a
 * span of the server's flag points at the offsets the operator sees.
 *
 * @since 0.1
 */
final class KitLevelOne {

    /** The most files of one skill, the {@code SKILL.md} included. */
    static final int MAX_FILES = 16;

    /** The most bytes of one file. */
    static final int MAX_FILE_BYTES = 64 * 1024;

    /** The most bytes of one skill. */
    static final int MAX_SKILL_BYTES = 256 * 1024;

    /** The most characters of an upstream tool name, its prefix included. */
    static final int MAX_UPSTREAM_NAME = 64;

    /** The prefix of every upstream tool name. */
    static final String UPSTREAM_PREFIX = "pm_up_";

    private static final String FILE_SIZE = "file_size";
    private static final Pattern TOOL_NAME = Pattern.compile(ProjectKit.TOOL_NAME_PATTERN);
    private static final Pattern OUTSIDE_UPSTREAM_NAME = Pattern.compile("[^a-z0-9_]");

    private final IngestionValidator validator = new IngestionValidator();
    private final Parser parser = Parser.builder().build();
    private final KitIntakePorts.SkillRules rules;
    private final KitIntakePorts.ToolBounds toolBounds;

    /**
     * The files of a skill as they were read, with what the reading already refused.
     *
     * @param files     the bytes per file name
     * @param structure the findings of the reading: a subdirectory, a link, too many or too large files
     */
    record SkillFiles(Map<String, byte[]> files, List<Finding> structure) {

        SkillFiles {
            files = Collections.unmodifiableMap(new TreeMap<>(files));
            structure = List.copyOf(structure);
        }

        /** @return the SHA-256 per file */
        Map<String, String> digests() {
            var digests = new TreeMap<String, String>();
            files.forEach((name, bytes) -> digests.put(name, KitVerdictCache.digest(bytes)));
            return digests;
        }
    }

    /**
     * What level 1 found, and what the later steps of the intake read.
     *
     * @param report       the findings
     * @param cleaned      the cleaned text per file or tool
     * @param description  the item's declared purpose
     * @param authorLabels the labels the item's own frontmatter declares
     */
    @Builder
    record Checked(KitLevelOneReport report, Map<String, String> cleaned, String description,
    List<String> authorLabels) {

        Checked {
            Objects.requireNonNull(report, "report");
            cleaned = Collections.unmodifiableMap(new TreeMap<>(cleaned));
            Objects.requireNonNull(description, "description");
            authorLabels = List.copyOf(authorLabels);
        }
    }

    KitLevelOne(KitIntakePorts.SkillRules rules, KitIntakePorts.ToolBounds toolBounds) {
        this.rules = Objects.requireNonNull(rules, "rules");
        this.toolBounds = Objects.requireNonNull(toolBounds, "toolBounds");
    }

    /**
     * Reads the files of a skill directory in place, bounded: a file above the size bound is not read, and no file is
     * read beyond the most files a skill may have; each such entry is a finding.
     *
     * @param directory the directory of the skill
     * @return the files with the findings of the reading
     * @throws IOException if the directory cannot be read
     */
    static SkillFiles read(Path directory) throws IOException {
        var files = new TreeMap<String, byte[]>();
        var structure = new ArrayList<Finding>();
        try (var entries = Files.list(directory)) {
            for (var entry : entries.sorted().toList()) {
                var name = entry.getFileName().toString();
                if (!Files.isRegularFile(entry, LinkOption.NOFOLLOW_LINKS)) {
                    structure.add(bounds(name, "no_subdirectory_or_link"));
                } else if (files.size() == MAX_FILES) {
                    structure.add(bounds(name, "file_count"));
                } else {
                    bounded(entry).ifPresentOrElse(bytes -> files.put(name, bytes),
                            () -> structure.add(bounds(name, FILE_SIZE)));
                }
            }
        }
        return new SkillFiles(files, structure);
    }

    /**
     * Reads a single downloaded file as the {@code SKILL.md} of a skill that has no other file.
     *
     * @param file the downloaded file
     * @return the skill's one file, or the finding that it is above the size bound
     * @throws IOException if the file cannot be read
     */
    static SkillFiles single(Path file) throws IOException {
        return bounded(file).map(bytes -> new SkillFiles(Map.of(KitDigests.SKILL_FILE, bytes), List.of()))
                .orElseGet(() -> new SkillFiles(Map.of(), List.of(bounds(KitDigests.SKILL_FILE, FILE_SIZE))));
    }

    /**
     * Reads a file through one handle that follows no link, and never more than the bound and one byte: a file that
     * grows or is exchanged for a link after it was listed is not read beyond the bound, nor through the link.
     *
     * @return the bytes, or empty for a file above the size bound
     * @throws IOException if the file cannot be opened or read, as a link cannot
     */
    private static Optional<byte[]> bounded(Path file) throws IOException {
        try (var channel = Files.newByteChannel(file, Set.<OpenOption>of(StandardOpenOption.READ,
                     LinkOption.NOFOLLOW_LINKS)); var in = Channels.newInputStream(channel)) {
            var bytes = in.readNBytes(MAX_FILE_BYTES + 1);
            return bytes.length > MAX_FILE_BYTES ? Optional.empty() : Optional.of(bytes);
        }
    }

    /**
     * @param name  the skill's name
     * @param skill the files of the skill
     * @return the findings, with the cleaned text of every file that is text
     */
    Checked check(String name, SkillFiles skill) {
        var findings = new ArrayList<>(skill.structure());
        var files = skill.files();
        if (!files.containsKey(KitDigests.SKILL_FILE)
                && findings.stream().noneMatch(found -> KitDigests.SKILL_FILE.equals(found.file()))) {
            findings.add(bounds(KitDigests.SKILL_FILE, "skill_file_missing"));
        }
        if (files.values().stream().mapToLong(bytes -> bytes.length).sum() > MAX_SKILL_BYTES) {
            findings.add(bounds(KitDigests.SKILL_FILE, "skill_size"));
        }
        var texts = new TreeMap<String, String>();
        files.forEach((file, bytes) -> {
            if (bytes.length > MAX_FILE_BYTES) {
                findings.add(bounds(file, FILE_SIZE));
            }
            if (file.indexOf('/') >= 0 || !KitGrammar.isContainedPath(file)) {
                findings.add(bounds(file, "file_name"));
            }
            text(bytes).ifPresentOrElse(text -> texts.put(file, text),
                    () -> findings.add(finding(file, KitLevelOneReport.FILE_UNREADABLE, "utf8", null)));
        });
        var cleaned = new TreeMap<String, String>();
        texts.forEach((file, text) -> cleaned.put(file, content(file, text, texts, findings)));
        var description = "";
        var authorLabels = List.<String>of();
        if (texts.size() == files.size() && texts.containsKey(KitDigests.SKILL_FILE)) {
            var reading = rules.check(name, texts);
            reading.violations().forEach(violation -> findings.add(finding(violation.file(),
                    KitLevelOneReport.RULE_VIOLATION, violation.rule(), violation.line())));
            description = reading.description();
            authorLabels = reading.authorLabels();
        }
        return new Checked(new KitLevelOneReport(findings), cleaned, description, authorLabels);
    }

    /**
     * @param serverId the server's id
     * @param tools    the server's fetched tools
     * @return the findings, with the text of every tool as the screener reads it
     */
    Checked checkTools(String serverId, List<KitTool> tools) {
        var findings = new ArrayList<Finding>();
        var cleaned = new TreeMap<String, String>();
        var upstreamNames = new HashMap<String, String>();
        for (var tool : tools) {
            var name = tool.name();
            var upstream = upstreamName(serverId, name);
            if (!TOOL_NAME.matcher(name).matches()) {
                findings.add(bounds(name, "tool_name"));
            }
            if (upstream.length() > MAX_UPSTREAM_NAME) {
                findings.add(bounds(name, "upstream_name_length"));
            }
            if (upstreamNames.putIfAbsent(upstream, name) != null) {
                findings.add(finding(name, KitLevelOneReport.TOOL_NAME_COLLISION, "upstream_name", upstream));
            }
            description(tool, findings);
            if (schemaText(tool).length() > toolBounds.maxSchemaLength()) {
                findings.add(bounds(name, "schema_length"));
            }
            cleaned.put(name, toolText(tool));
        }
        return new Checked(new KitLevelOneReport(findings), cleaned, serverId, List.of());
    }

    /**
     * @param serverId the server's id
     * @param tool     the server's name of a tool
     * @return the name the tool is offered to a worker under: every character outside {@code [a-z0-9_]} replaced
     */
    static String upstreamName(String serverId, String tool) {
        return UPSTREAM_PREFIX + serverId + "_" + OUTSIDE_UPSTREAM_NAME.matcher(tool).replaceAll("_");
    }

    /**
     * @param tool a tool
     * @return the text of the tool that is screened and digested: its name, description, schemas and annotations
     */
    static String toolText(KitTool tool) {
        return tool.name() + "\n" + Objects.requireNonNullElse(tool.description(), "") + "\n" + schemaText(tool);
    }

    private static String schemaText(KitTool tool) {
        return tool.inputSchema().toJson() + "\n"
                + (tool.outputSchema() == null ? "" : tool.outputSchema().toJson()) + "\n"
                + (tool.annotations() == null ? "" : tool.annotations().toJson());
    }

    private void description(KitTool tool, List<Finding> findings) {
        var description = tool.description();
        if (description == null) {
            return;
        }
        if (description.length() > toolBounds.maxDescriptionLength()) {
            findings.add(bounds(tool.name(), "description_length"));
        }
        if (description.lines().count() > 1) {
            findings.add(bounds(tool.name(), "description_single_line"));
        }
        var validation = validator.validate(description, IngestionValidator.Mode.REFUSING, null,
                IngestionValidator.Context.closed());
        validation.findings().forEach(found -> findings.add(finding(tool.name(),
                KitLevelOneReport.CONTENT_REFUSED, found.kind(), found.detail())));
        if (validation.unicode().changed()) {
            findings.add(finding(tool.name(), KitLevelOneReport.CONTENT_REFUSED, "unicode", null));
        }
    }

    /** Stages 1 to 3 in refusing mode, and the rule that a link names a file of the skill. */
    private String content(String file, String text, Map<String, String> texts, List<Finding> findings) {
        var validation = validator.validate(text, IngestionValidator.Mode.REFUSING, null,
                IngestionValidator.Context.closed());
        validation.findings().forEach(found -> findings.add(finding(file, KitLevelOneReport.CONTENT_REFUSED,
                found.kind(), found.detail())));
        if (validation.unicode().changed()) {
            findings.add(finding(file, KitLevelOneReport.CONTENT_REFUSED, "unicode", null));
        }
        parser.parse(validation.cleaned()).accept(new AbstractVisitor() {
            @Override
            public void visit(Link link) {
                var target = withinSkill(withoutFragment(link.getDestination()));
                if (!target.isEmpty() && !texts.containsKey(target)) {
                    findings.add(finding(file, KitLevelOneReport.CONTENT_REFUSED, "link_outside_skill",
                            link.getDestination()));
                }
                visitChildren(link);
            }
        });
        return validation.cleaned();
    }

    /** A link names a file of the skill also where it says so with a leading {@code ./}. */
    private static String withinSkill(String target) {
        var name = target;
        while (name.startsWith("./")) {
            name = name.substring(2);
        }
        return name;
    }

    private static String withoutFragment(String destination) {
        var fragment = destination.indexOf('#');
        return fragment < 0 ? destination : destination.substring(0, fragment);
    }

    private static Optional<String> text(byte[] bytes) {
        try {
            return Optional.of(UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString());
        } catch (CharacterCodingException _) {
            return Optional.empty();
        }
    }

    private static Finding bounds(String file, String rule) {
        return finding(file, KitLevelOneReport.BOUNDS_EXCEEDED, rule, null);
    }

    private static Finding finding(String file, String reason, String rule, @Nullable String line) {
        return new Finding(file, reason, rule, line);
    }
}
