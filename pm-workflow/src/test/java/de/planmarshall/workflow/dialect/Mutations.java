/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dialect;

import java.util.List;
import java.util.Map;

/**
 * The altered unit texts of the dialect tests: each takes one line of a valid unit of the test resources and writes
 * another in its place. The lines are the contract: each is one production of the workflow language, written right
 * or wrong.
 */
final class Mutations {

    static final String PLAN = "dsl/valid/plan-unit.pmwf";
    static final String SESSION = "dsl/valid/session-unit.pmwf";
    static final String ENTITY = "dsl/valid/adjudicate-unit.pmwf";
    static final String CALLED = "dsl/valid/subworkflow-unit.pmwf";
    static final String INSTANCE = "dsl/valid/instance-unit.pmwf";

    private static final String SKILL = "    skill pm/plan/init";
    private static final String FACTS = "    facts plan.read-facts";
    private static final String DECLARE = "declare floor = 0";
    private static final String COMPLETES = "            completes init:prepare as done";
    private static final String CALL =
            "    call git.commit_and_push(push = enabled, attempts = 2, targets = [origin, Mirror])";
    private static final String ROUTE_GUARD = "            guard result.pushed\n";
    private static final String HEADER = "workflow plan version 3 format 1";
    private static final String QUORUM = "decide approach -> quorum(architect, reviewer, 75)";
    private static final String MODEL_JOB = "    job llm decision role each adjudicate.list-roles";
    private static final String RESULT = "result schema[commit-result]";
    private static final String CONSULT = "    consult role reviewer\n";
    private static final String LINK = "    link next proceed ()";
    private static final String PARAMS = "(note: text, size: text[1..80]?)";
    private static final String LINK_GUARD = "        guard in_worktree or has_open_findings and not all_tasks_completed";
    private static final String CONFIG =
            "        depends_on_config [project.review.currency=exact_sha, derived.push_remote=origin]";
    private static final String DO = "        do setup.proceed";
    private static final String QUESTION = "    question clarification";

    /**
     * The altered line the product reads and the shared core refuses, with the rule id of the dialect: the pinned
     * difference of another format.
     */
    static final Map<String, String> GAPS = Map.of(
            "workflow plan version 3 format 2", "plan.format-newer");

    private Mutations() {
    }

    static List<Mutation> agreed() {
        return all().stream().filter(mutation -> !GAPS.containsKey(mutation.written())).toList();
    }

    static List<Mutation> gaps() {
        return all().stream().filter(mutation -> GAPS.containsKey(mutation.written())).toList();
    }

    /**
     * One altered text.
     *
     * @param resource the unit of the test resources
     * @param line     the text that is replaced, which stands once in the unit
     * @param written  the text written in its place
     */
    record Mutation(String resource, String line, String written) {

        String text() {
            var text = UnitFiles.read(resource);
            var at = text.indexOf(line);
            if (at < 0 || text.indexOf(line, at + 1) >= 0) {
                throw new IllegalStateException("'%s' does not stand once in %s".formatted(line, resource));
            }
            return text.substring(0, at) + written + text.substring(at + line.length());
        }

        @Override
        public String toString() {
            return written.strip().lines().findFirst().orElse("") + (written.contains("\n") ? " …" : "");
        }
    }

    static List<Mutation> all() {
        return List.of(
                new Mutation(PLAN, DECLARE, "declare floor 0"),
                new Mutation(PLAN, DECLARE, "declare max_rounds = 4"),
                new Mutation(PLAN, DECLARE, "declare floor = [Chat, Chat]"),
                new Mutation(PLAN, DECLARE, "declare floor = -1"),
                new Mutation(PLAN, DECLARE, "declare floor ="),
                new Mutation(PLAN, DECLARE, "declare state = 1"),
                new Mutation(PLAN, DECLARE, "declare floor = 0 extra"),
                new Mutation(PLAN, DECLARE, "declare floor = []"),
                new Mutation(PLAN, DECLARE, "declare Floor = 0"),
                new Mutation(PLAN, DECLARE, "declare floor = 99999999999"),
                new Mutation(PLAN, DECLARE, "declare floor = [a, 1]"),
                new Mutation(PLAN, DECLARE, "declare floor = slot.branch"),
                new Mutation(PLAN, DECLARE, "declare floor = slot.Branch"),
                new Mutation(PLAN, DECLARE, "declare floor = [origin, Mirror]"),
                new Mutation(SESSION, CONFIG, "        depends_on_config [a.b=c.d, e.f=true]"),
                new Mutation(SESSION, LINK_GUARD, "        guard (in_worktree or has_open_findings) or all_tasks_completed"),
                new Mutation(SESSION, LINK_GUARD, "        guard not (in_worktree or (has_open_findings or all_tasks_completed))"),
                new Mutation(PLAN, DECLARE, "declare"),
                new Mutation(PLAN, DECLARE, "decide floor -> ask\ndeclare later = 1"),
                new Mutation(PLAN, SKILL, "    skill plan/init"),
                new Mutation(PLAN, SKILL, "    skill pm/Plan"),
                new Mutation(PLAN, SKILL, "    skill pm/plan/init extra"),
                new Mutation(PLAN, SKILL, "    skill pm"),
                new Mutation(PLAN, SKILL, "    skill pm/"),
                new Mutation(PLAN, SKILL, "    skill"),
                new Mutation(PLAN, SKILL, SKILL + "\n" + SKILL),
                new Mutation(PLAN, FACTS, "    facts plan"),
                new Mutation(PLAN, FACTS, "    facts"),
                new Mutation(PLAN, FACTS, "    facts plan.read-facts extra"),
                new Mutation(PLAN, FACTS, FACTS + "\n" + FACTS),
                new Mutation(PLAN, FACTS, FACTS + "\n" + SKILL),
                new Mutation(PLAN, FACTS, FACTS + "\n    fills slot.branch from git.current-branch"),
                new Mutation(PLAN, FACTS, "    fills slot.branch from git.current-branch\n" + FACTS),
                new Mutation(PLAN, FACTS, "    fills branch from git.current-branch"),
                new Mutation(PLAN, FACTS, "    fills slot.branch git.current-branch"),
                new Mutation(PLAN, FACTS, "    fills slot.branch from git"),
                new Mutation(PLAN, FACTS, "    fills slot.Branch from git.current-branch"),
                new Mutation(PLAN, FACTS, "    fills slot.branch from git.current-branch extra"),
                new Mutation(PLAN, FACTS, "    fills slot.state from git.current-branch"),
                new Mutation(PLAN, "    auto plan.prepare", "    auto plan"),
                new Mutation(PLAN, "    auto plan.prepare", "    auto plan.prepare(mode = strict)"),
                new Mutation(PLAN, "    auto plan.prepare", "    auto plan.state"),
                new Mutation(PLAN, "    auto plan.prepare", "    auto a.b.c"),
                new Mutation(PLAN, COMPLETES, "            completes init:prepare as finished"),
                new Mutation(PLAN, COMPLETES, "            completes init as done"),
                new Mutation(PLAN, COMPLETES, "            completes init:prepare done"),
                new Mutation(PLAN, COMPLETES, "            completes init:prepare as"),
                new Mutation(PLAN, COMPLETES, "            completes init:prepare as done extra"),
                new Mutation(PLAN, COMPLETES, "            completes Init:prepare as done"),
                new Mutation(PLAN, COMPLETES, "            completes"),
                new Mutation(PLAN, "    job build.compile", "    job build"),
                new Mutation(PLAN, "    job build.compile", "    job build.compile extra"),
                new Mutation(PLAN, "    job build.compile", "    job"),
                new Mutation(PLAN, "    job build.compile", "    job build.compile\n    consult role reviewer"),
                new Mutation(PLAN, "    composite_job build.compose-all", "    composite_job"),
                new Mutation(PLAN, "    composite_job build.compose-all", "    composite_job build.Compose"),
                new Mutation(PLAN, CALL, "    call git.commit_and_push(push = slot.branch)"),
                new Mutation(PLAN, CALL, "    call git.commit_and_push(push = other.branch)"),
                new Mutation(PLAN, CALL, "    call git.commit_and_push(push = slot.state)"),
                new Mutation(PLAN, CALL, "    call git.commit_and_push(push = [])"),
                new Mutation(PLAN, CALL, "    call git.commit_and_push(push = enabled, push = enabled)"),
                new Mutation(PLAN, CALL, "    call git.commit_and_push entry stage (push = enabled)"),
                new Mutation(PLAN, CALL, "    call git.commit_and_push(state = enabled)"),
                new Mutation(PLAN, ROUTE_GUARD, "            guard in_worktree\n"),
                new Mutation(PLAN, ROUTE_GUARD, "            guard result.pushed and result.pushed\n"),
                new Mutation(PLAN, ROUTE_GUARD, "            guard result\n"),
                new Mutation(PLAN, ROUTE_GUARD, "            guard result.Pushed\n"),
                new Mutation(PLAN, ROUTE_GUARD, "            guard result.state\n"),
                new Mutation(PLAN, ROUTE_GUARD, "            guard not not result.pushed\n"),
                new Mutation(PLAN, ROUTE_GUARD, "            guard (result.pushed)\n"),
                new Mutation(PLAN, ROUTE_GUARD, "            guard result.pushed extra\n"),
                new Mutation(PLAN, ROUTE_GUARD, "            guard\n"),
                new Mutation(PLAN, ROUTE_GUARD, "            guard result.pushed\n            depends_on_config [a.b=c]\n"),
                new Mutation(PLAN, ROUTE_GUARD, "            guard result.pushed\n            completes init:prepare as done\n"),
                new Mutation(PLAN, "terminal merged success", "terminal merged stepped_out"),
                new Mutation(PLAN, "terminal merged success", "terminal merged bogus"),
                new Mutation(PLAN, "terminal merged success", "terminal state success"),
                new Mutation(PLAN, "start init.begin", "start init.begin\nresult schema[x]"),
                new Mutation(PLAN, "start init.begin", "result schema[x]\nstart init.begin"),
                new Mutation(PLAN, "scope plan", "scope plan\ninstance {}"),
                new Mutation(PLAN, HEADER, HEADER + " derived_from 2"),
                new Mutation(PLAN, HEADER, HEADER + " derived_from 0"),
                new Mutation(PLAN, HEADER, HEADER + " derived_from x"),
                new Mutation(PLAN, HEADER, HEADER + " derived_from"),
                new Mutation(PLAN, HEADER, HEADER + " derived_from 2 3"),
                new Mutation(PLAN, HEADER, "workflow plan version 3 format 2"),
                new Mutation(PLAN, HEADER, "workflow state version 3 format 1"),
                new Mutation(ENTITY, "decide interpretation -> ask", "decide interpretation -> vote"),
                new Mutation(ENTITY, "decide interpretation -> ask", "decide interpretation ask"),
                new Mutation(ENTITY, "decide interpretation -> ask", "decide interpretation -> ask extra"),
                new Mutation(ENTITY, "decide interpretation -> ask", "decide approach -> ask"),
                new Mutation(ENTITY, "decide interpretation -> ask", "decide state -> ask"),
                new Mutation(ENTITY, QUORUM, "decide approach -> quorum(architect, 101)"),
                new Mutation(ENTITY, QUORUM, "decide approach -> quorum(architect, 0)"),
                new Mutation(ENTITY, QUORUM, "decide approach -> quorum(75)"),
                new Mutation(ENTITY, QUORUM, "decide approach -> quorum(architect, architect, 75)"),
                new Mutation(ENTITY, QUORUM, "decide approach -> quorum(architect, reviewer)"),
                new Mutation(ENTITY, QUORUM, "decide approach -> quorum(architect, 75"),
                new Mutation(ENTITY, QUORUM, "decide approach -> quorum architect, 75)"),
                new Mutation(ENTITY, MODEL_JOB, "    job llm decision role"),
                new Mutation(ENTITY, MODEL_JOB, "    job llm decision"),
                new Mutation(ENTITY, MODEL_JOB, "    job llm"),
                new Mutation(ENTITY, MODEL_JOB, "    job llm decision role reviewer each"),
                new Mutation(ENTITY, MODEL_JOB, "    job llm decision role reviewer ask fresh"),
                new Mutation(ENTITY, MODEL_JOB, "    job llm decision role reviewer fresh"),
                new Mutation(ENTITY, MODEL_JOB, "    job llm decision role reviewer ask extra"),
                new Mutation(ENTITY, MODEL_JOB, "    job llm Decision role reviewer"),
                new Mutation(ENTITY, MODEL_JOB, "    job llm decision role state"),
                new Mutation(ENTITY, MODEL_JOB, "    job llm decision role each adjudicate"),
                new Mutation(ENTITY, MODEL_JOB, "    job llm decision role reviewer each adjudicate.list-roles ask"),
                new Mutation(ENTITY, MODEL_JOB, "    job llm decision reviewer"),
                new Mutation(CALLED, RESULT, "result commit-result"),
                new Mutation(CALLED, RESULT, "result schema[Commit]"),
                new Mutation(CALLED, RESULT, "result schema[commit-result] extra"),
                new Mutation(CALLED, RESULT, "result schema[commit-result"),
                new Mutation(CALLED, RESULT, "result"),
                new Mutation(CALLED, RESULT, RESULT + "\n" + RESULT),
                new Mutation(CALLED, RESULT, "declare floor = 0\n" + RESULT),
                new Mutation(CALLED, CONSULT, "    consult reviewer\n"),
                new Mutation(CALLED, CONSULT, "    consult role reviewer extra\n"),
                new Mutation(CALLED, CONSULT, "    consult role\n"),
                new Mutation(CALLED, CONSULT, "    consult role architect\n"),
                new Mutation(CALLED, CONSULT, "    consult role implementer\n"),
                new Mutation(CALLED, CONSULT, "    consult role state\n"),
                new Mutation(CALLED, " each git.list-changes ask", " each git.list-changes"),
                new Mutation(CALLED, " each git.list-changes ask", " each git.list-changes ask fresh"),
                new Mutation(CALLED, "entry stage -> git.stage", "entry state -> git.stage"),
                new Mutation(CALLED, "input_type: int\n", "input_type: text[1..20]\n"),
                new Mutation(CALLED, "input_type: int\n", "input_type: text\n"),
                new Mutation(CALLED, "input_type: int\n", "input_type: int\ninput_default: 3\n"),
                new Mutation(CALLED, "input_type: int\n", "input_type: int\ninput_default: three\n"),
                new Mutation(CALLED, "input_type: int\n", "input_type: int\ninput_fallback: project.depth\n"),
                new Mutation(CALLED, "input_type: int\n", "input_type: int?\n"),
                new Mutation(CALLED, "input_type: int\n", "input_type: path\n"),
                new Mutation(CALLED, "input_type: int\n", "input_type: commit_message[1..200]\n"),
                new Mutation(CALLED, "input_type: int\n", "input_type: list<path>[0..5]\n"),
                new Mutation(CALLED, "input_type: int\n", "input_type: int\ninput_description: How deep.\n"),
                new Mutation(CALLED, "Mirror]>\n", "Mirror]>\ninput_default: []\n"),
                new Mutation(CALLED, "Mirror]>\n", "Mirror]>\ninput_default: [origin]\n"),
                new Mutation(CALLED, "Mirror]>\n", "Mirror]>\ninput_default: [origin, Mirror]\n"),
                new Mutation(CALLED, "input_type: enum[enabled|disabled]", "input_type: enum[enabled|disabled]\ninput_default: enabled"),
                new Mutation(CALLED, "exit: skipped", "exit: skipped\nreads_config: project.depth\nreads_fact: change.size"),
                new Mutation(CALLED, "exit: skipped", "exit: skipped\nslot: branch\nslot_type: text[1..80]\nslot_description: The branch."),
                new Mutation(SESSION, LINK, "    link next state ()"),
                new Mutation(SESSION, LINK, "    link next consult ()"),
                new Mutation(SESSION, LINK, "    link next consult:consult ()"),
                new Mutation(SESSION, LINK, "    link bogus proceed ()"),
                new Mutation(SESSION, LINK, "    link next proceed [bogus] ()"),
                new Mutation(SESSION, LINK, "    link next proceed"),
                new Mutation(SESSION, LINK, "    link next retry ()"),
                new Mutation(SESSION, LINK, "    link next proceed ()\n        skill pm/plan"),
                new Mutation(SESSION, PARAMS, "(note: text, note: text)"),
                new Mutation(SESSION, PARAMS, "(note: secret[1..8])"),
                new Mutation(SESSION, PARAMS, "(note: secret)"),
                new Mutation(SESSION, PARAMS, "(note: secret[x])"),
                new Mutation(SESSION, PARAMS, "(note: secret[1..8]?, size: secret[2..2])"),
                new Mutation(SESSION, PARAMS, "(note: list<secret>)"),
                new Mutation(SESSION, PARAMS, "(note: text[0..0])"),
                new Mutation(SESSION, PARAMS, "(note: text[5..1])"),
                new Mutation(SESSION, PARAMS, "(state: text)"),
                new Mutation(SESSION, PARAMS, "(note: schema[Bad])"),
                new Mutation(SESSION, PARAMS, "(note: schema)"),
                new Mutation(SESSION, PARAMS, "(note: bogus)"),
                new Mutation(SESSION, PARAMS, "(note: int[0..0])"),
                new Mutation(SESSION, PARAMS, "(note: enum[a|a])"),
                new Mutation(SESSION, PARAMS, "(size: text, note: text, sizes: list<text>)"),
                new Mutation(SESSION, PARAMS, "(note text)"),
                new Mutation(SESSION, LINK_GUARD, "        guard result.pushed"),
                new Mutation(SESSION, LINK_GUARD, "        guard predicate:setup"),
                new Mutation(SESSION, LINK_GUARD, "        guard predicate:setup.state"),
                new Mutation(SESSION, LINK_GUARD, "        guard predicate:"),
                new Mutation(SESSION, LINK_GUARD, "        guard in_worktree(now)"),
                new Mutation(SESSION, LINK_GUARD, "        guard bogus"),
                new Mutation(SESSION, LINK_GUARD, "        guard in_worktree and"),
                new Mutation(SESSION, LINK_GUARD, "        guard (in_worktree and has_open_findings) and all_tasks_completed"),
                new Mutation(SESSION, LINK_GUARD, "        guard in_worktree and (has_open_findings and all_tasks_completed)"),
                new Mutation(SESSION, LINK_GUARD, "        guard not not in_worktree"),
                new Mutation(SESSION, CONFIG, "        depends_on_config []"),
                new Mutation(SESSION, CONFIG, "        depends_on_config [a=b]"),
                new Mutation(SESSION, CONFIG, "        depends_on_config [project.review.currency]"),
                new Mutation(SESSION, CONFIG, "        depends_on_config [a.b=c, a.b=d]"),
                new Mutation(SESSION, CONFIG, "        depends_on_config [a.b=c"),
                new Mutation(SESSION, CONFIG, "        depends_on_config a.b=c"),
                new Mutation(SESSION, CONFIG, "        depends_on_config [a.b=c] extra"),
                new Mutation(SESSION, CONFIG, "        depends_on_config [a.B=c]"),
                new Mutation(SESSION, CONFIG, "        depends_on_config [a.b=1, c.d=E, e.f.g=h-i]"),
                new Mutation(SESSION, CONFIG, "        depends_on_config [a.b=c]\n        depends_on_config [a.b=c]"),
                new Mutation(SESSION, CONFIG, "        depends_on_config"),
                new Mutation(SESSION, DO, "        do setup"),
                new Mutation(SESSION, DO, "        do setup.proceed(mode = strict)"),
                new Mutation(SESSION, DO, "        depends_on_config [a.b=c]\n" + DO),
                new Mutation(SESSION, "detour:<entity>", "detour:<other>"),
                new Mutation(SESSION, "detour:<entity>", "detour:state"),
                new Mutation(SESSION, QUESTION, "    question"),
                new Mutation(SESSION, QUESTION, "    question clarification extra"),
                new Mutation(SESSION, QUESTION, "    question Clarification"),
                new Mutation(SESSION, QUESTION, "    question state"),
                new Mutation(SESSION, QUESTION, "    question clarification\n    consult role reviewer"),
                new Mutation(INSTANCE, "scope plan", "instance {}\nscope plan"),
                new Mutation(INSTANCE, "scope plan", "declare floor = 0\nscope plan"),
                new Mutation(INSTANCE, "instance {", "instance   {"),
                new Mutation(INSTANCE, "instance {", "instance {\"zzz\":1,"),
                new Mutation(INSTANCE, "instance {", "instance # {"),
                new Mutation(PLAN, "    auto plan.prepare", "    auto plan.prepare()"),
                new Mutation(SESSION, DO, "        do setup.proceed()"),
                new Mutation(SESSION, LINK_GUARD, "        guard in_worktree()"),
                new Mutation(SESSION, LINK_GUARD, "        guard predicate:setup.check()"),
                new Mutation(PLAN, ROUTE_GUARD, "            guard result.pushed()\n"),
                new Mutation(PLAN, ROUTE_GUARD, "            guard result.pushed(a = b)\n"),
                new Mutation(PLAN, HEADER, "workflow plan version 3 format 1 declare x = 1"),
                new Mutation(PLAN, "start init.begin", "start consult"),
                new Mutation(CALLED, "entry stage -> git.stage", "entry stage -> consult.x"),
                new Mutation(PLAN, CALL, "    call\tconsult.x()"),
                new Mutation(PLAN, "scope plan", "  scope plan\ncompletes a:b as done"),
                new Mutation(PLAN, "scope plan", "\tscope plan\nskill pm/plan"),
                new Mutation(INSTANCE, "scope plan", "  instance {x\nscope plan"),
                new Mutation(INSTANCE, "scope plan", "instance\t{x\nscope plan"),
                new Mutation(SESSION, PARAMS, "(note: secret[01..8])"),
                new Mutation(SESSION, PARAMS, "(note: secret[1..08])"),
                new Mutation(PLAN, HEADER, "workflow consult version 3 format 1"),
                new Mutation(PLAN, HEADER, "workflow plan.consult version 3 format 1"),
                new Mutation(PLAN, DECLARE, "declare floor=0"),
                new Mutation(PLAN, DECLARE, "declare floor = [ Chat , Chat ]"),
                new Mutation(ENTITY, QUORUM, "decide approach -> quorum ( architect , reviewer , 75 )"),
                new Mutation(CALLED, RESULT, "result schema[ commit-result ]"),
                new Mutation(SESSION, CONFIG,
                        "        depends_on_config [project.review.currency=exact_sha,derived.push_remote = origin]"),
                new Mutation(SESSION, PARAMS, "(note: text, size: secret[ 1 .. 8 ]?)"),
                new Mutation(PLAN, SKILL, "    skill pm / plan / init"),
                new Mutation(PLAN, FACTS, "    facts plan . read-facts"),
                new Mutation(PLAN, COMPLETES, "            completes init : prepare as done"),
                new Mutation(PLAN, FACTS, "    fills slot . branch from git . current-branch"),
                new Mutation(PLAN, "    job build.compile", "    job build . compile"),
                new Mutation(ENTITY, MODEL_JOB, "    job llm decision role each adjudicate . list-roles"));
    }
}
