/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.build.BuildLogText;
import de.planmarshall.core.buildsystem.BuildSystemRecord;
import de.planmarshall.core.buildsystem.BuildSystemRecords;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;

/**
 * The adapter from the native build log parsers to the runner's {@link SubprocessJobRunner.OutputParser} (Job Runtime
 * § Native Build Output Parsers and § Unparseable Output Fallback).
 * <p>
 * The build-system record of the job's build system names its build-log parser through {@code log_parser}; the parser
 * is looked up in {@link BuildLogParsers} by that id and never selected by a switch over the build system enum. An
 * unknown build system of a budget key and a job of a kind other than {@code build} yield
 * {@link JobEvidence.ParseResult#NOTHING}; an unknown parser id is refused with its name. The parsers themselves
 * carry the parse semantics and the cut-log population rules (Domain Extensions § Catalogues as Data, Build Systems).
 *
 * @since 0.1
 */
public final class BuildOutputParser implements SubprocessJobRunner.OutputParser {

    private static final BuildLogParsers PARSERS = BuildLogParsers.compiled();

    private final BuildSystemRecords records;

    /** Uses the shipped build-system catalogue. */
    public BuildOutputParser() {
        this(BuildSystemRecords.compiled());
    }

    /** @param records the build-system records the parser reads the job's build system from */
    BuildOutputParser(BuildSystemRecords records) {
        this.records = Objects.requireNonNull(records, "records");
    }

    /**
     * Parses the log of an ended job whose read may have cut it.
     *
     * @param job       the job record, whose kind and budget key select the record and its parser
     * @param output    the job's output after its launch report
     * @param outputCut whether the job log was longer than {@code JobLog.MAX_BYTES}
     * @return what the selected parser found, or {@link JobEvidence.ParseResult#NOTHING}
     */
    @Override
    public JobEvidence.ParseResult parse(JobRecord job, String output, boolean outputCut) {
        if (job.kind() == JobId.Kind.SPEECH) {
            // an empty text is an answer: the program heard nothing
            return JobEvidence.ParseResult.builder().successMarker(true).diagnostics(0)
                    .contradictingEvidence(false).build();
        }
        if (job.kind() != JobId.Kind.BUILD) {
            return JobEvidence.ParseResult.NOTHING;
        }
        var text = BuildLogText.boundLines(BuildLogText.stripAnsi(output));
        var verb = verb(job.budgetKey());
        return buildSystemRecord(job)
                .flatMap(BuildOutputParser::parse)
                .flatMap(parser -> parser.parse(verb, text, outputCut))
                .orElse(JobEvidence.ParseResult.NOTHING);
    }

    private Optional<BuildSystemRecord> buildSystemRecord(JobRecord job) {
        return records.find(buildSystem(job));
    }

    /**
     * The build system of a build job, read from its budget key {@code <build_system>:<verb>[@<module_id>]}. This is the
     * one place that reads it: the parser of the job's log and the settlement of its gate ask here.
     *
     * @param job the record of a job, which validates the grammar of the key
     * @return the id of the build system, which no catalogue has to know
     */
    static String buildSystem(JobRecord job) {
        var key = job.budgetKey();
        return key.substring(0, key.indexOf(':'));
    }

    private static Optional<BuildLogParsers.Parser> parse(BuildSystemRecord buildSystem) {
        if (BuildLogParsers.PROJECT_SCRIPT.equals(buildSystem.logParser())) {
            return Optional.empty();
        }
        return Optional.of(PARSERS.require(buildSystem.logParser()));
    }

    // The verb of a budget key <build_system>:<verb>[@<module_id>]; the job record validates the key's grammar.
    private static String verb(String key) {
        var separator = key.indexOf(':');
        var module = key.indexOf('@', separator + 1);
        return module < 0 ? key.substring(separator + 1) : key.substring(separator + 1, module);
    }
}
