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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.kit.KitIntakePorts.Screener;
import de.planmarshall.runtime.kit.KitIntakePorts.Subject;

/**
 * Level 2 of the kit's intake (PM-SKILL-6, PM-SEC-1): the screener's verdict per file or tool, taken from the cache by
 * the digest of the cleaned text or asked of the screener in one task, and the server's flag on an absolute address,
 * computed from the cleaned text on every call. The step fails closed: a task that closed without a verdict, its role
 * unqualified included, a part the answer does not name and a verdict outside the closed list all count as
 * {@code suspicious}, and none of them is cached.
 *
 * @since 0.1
 */
@UtilityClass
class KitScreenings {

    /**
     * @param ports       the screener and the verdict cache
     * @param item        the item with the cleaned text of all its parts
     * @param toScreen    the parts to judge: all of a new item, the changed ones of an update
     * @param skill       whether the parts are the files of a skill, which the server's flag reads
     * @param priorReason why the item counts as suspicious whatever is found now, or {@code null}
     * @return what level 2 found
     */
    static KitScreening screen(KitIntakePorts ports, Subject item, Set<String> toScreen, boolean skill,
            @Nullable String priorReason) {
        var parts = new LinkedHashMap<String, KitScreening.Part>();
        var unknown = new LinkedHashMap<String, String>();
        for (var name : toScreen) {
            var text = item.parts().get(name);
            ports.verdicts().get(text).ifPresentOrElse(
                    cached -> parts.put(name, new KitScreening.Part(cached.verdict(), cached.spans(), true)),
                    () -> unknown.put(name, text));
        }
        var lostReason = priorReason;
        if (!unknown.isEmpty()) {
            var answer = complete(ports.screener().screen(new Subject(item.itemId(), item.description(), unknown)),
                    unknown.keySet());
            if (answer instanceof Screener.Answer.Lost(var reason)) {
                lostReason = reason;
            }
            unknown.forEach((name, text) -> parts.put(name, judged(ports.verdicts(), text, answer, name)));
        }
        var suspicious = lostReason != null || parts.values().stream()
                .anyMatch(part -> IntakeVerdict.SUSPICIOUS.equals(part.verdict()));
        var screenerVerdict = suspicious ? IntakeVerdict.SUSPICIOUS : IntakeVerdict.CLEAN;
        var screenerSpans = new ArrayList<AbsoluteAddressScan.Span>();
        parts.values().forEach(part -> screenerSpans.addAll(part.spans()));
        var outcome = IntakeVerdict.evaluate(screenerVerdict, screenerSpans, skill ? files(item.parts()) : Map.of());
        return new KitScreening(outcome.verdict(), parts, outcome.flagSpans(), lostReason);
    }

    /**
     * An answer is used only if it judges exactly the parts that were asked: with a part missing or one too many, no
     * verdict of it counts, and none is cached.
     */
    private static Screener.Answer complete(Screener.Answer answer, Set<String> asked) {
        return answer instanceof Screener.Answer.Verdicts(var verdicts) && !verdicts.keySet().equals(asked)
                ? new Screener.Answer.Verdicts(Map.of()) : answer;
    }

    private static KitScreening.Part judged(KitVerdictCache cache, String text, Screener.Answer answer, String name) {
        if (answer instanceof Screener.Answer.Verdicts(var verdicts)) {
            var verdict = verdicts.get(name);
            if (verdict != null && isClosedVerdict(verdict.verdict())) {
                cache.put(text, verdict);
                return new KitScreening.Part(verdict.verdict(), verdict.spans(), false);
            }
        }
        return new KitScreening.Part(IntakeVerdict.SUSPICIOUS, List.of(), false);
    }

    private static boolean isClosedVerdict(String verdict) {
        return IntakeVerdict.CLEAN.equals(verdict) || IntakeVerdict.SUSPICIOUS.equals(verdict);
    }

    private static Map<Path, String> files(Map<String, String> parts) {
        var files = new LinkedHashMap<Path, String>();
        parts.forEach((name, text) -> files.put(Path.of(name), text));
        return files;
    }
}
