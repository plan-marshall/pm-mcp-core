/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.testing;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.QuestionChannel;
import de.planmarshall.core.store.QuestionEvent;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.core.store.QuestionRecordCodec;

/**
 * The question log of a scope that is about to end: one answered question and two open ones. The ids are the contract
 * the tests name the questions by.
 *
 * @since 0.1
 */
@UtilityClass
public final class ScopeQuestions {

    /** The closing lines the log has once its scope ended: the answer stays, and each open question is cancelled. */
    public static final List<String> CLOSED_BY_THE_END = List.of("Q-001 answered null", "Q-002 cancelled scope_ended",
            "Q-003 cancelled scope_ended");

    /**
     * @param scope the scope whose log is written; its directory exists
     * @param at    when the questions were asked
     */
    public static void write(JournalScope scope, Instant at) throws IOException {
        var log = new ByteArrayOutputStream();
        for (var line : List.of(asked("Q-001", at), asked("Q-002", at), answered("Q-001", at), asked("Q-003", at))) {
            log.writeBytes(QuestionRecordCodec.write(line));
            log.write('\n');
        }
        Files.write(new QuestionLog(scope).store(), log.toByteArray());
    }

    /**
     * @param directory the directory of the scope, an archived one included
     * @return each closing line as its question, its event and its reason, in the order of the questions
     */
    public static List<String> closings(Path directory) throws IOException {
        var file = directory.resolve(QuestionLog.FILE_NAME);
        try (Stream<String> lines = Files.lines(file)) {
            return lines.map(line -> QuestionRecordCodec.read(file, line.getBytes(StandardCharsets.UTF_8)))
                    .filter(QuestionRecord::closes)
                    .map(line -> "%s %s %s".formatted(line.questionId(), line.event().wireName(), line.reason()))
                    .sorted().toList();
        }
    }

    private static QuestionRecord asked(String questionId, Instant at) {
        return QuestionRecord.builder().event(QuestionEvent.ASKED).questionId(questionId)
                .questionClass(QuestionRecord.QuestionClass.TASK).origin(QuestionRecord.Origin.SERVER)
                .sourceEntity("state").questionSet(questionId).revision(1)
                .decision(new QuestionRecord.Decision("Title", "Header", "", List.of(),
                        QuestionRecord.Reversibility.REVERSIBLE))
                .envelope("{}").at(at).build();
    }

    private static QuestionRecord answered(String questionId, Instant at) {
        return QuestionRecord.builder().event(QuestionEvent.ANSWERED).questionId(questionId).revision(1)
                .decisionId("D-0001")
                .answer(new QuestionRecord.Answer(QuestionRecord.AnswerKind.CHOSEN, List.of("yes"), null, null, null,
                        null, false, null))
                .channel(QuestionChannel.CLI).at(at).build();
    }
}
