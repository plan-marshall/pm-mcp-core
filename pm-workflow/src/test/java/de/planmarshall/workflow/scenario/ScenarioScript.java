/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.scenario;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;


import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;

import de.planmarshall.core.store.JournalScopeType;

/**
 * A scenario script of the replay harness {@code pm-scenario} (PM-TEST-4), read from its text: the scenario's name,
 * the declarations of its scripted workers, and its steps in order.
 * <p>
 * The text uses the line syntax of the harness: a first line {@code scenario <name>}, then one directive per line,
 * words separated by blanks, a {@code #} outside a quoted string starting a comment, and the JSON-shaped argument of
 * {@code complete_job}, {@code answer_question}, {@code operator_do} and {@code worker_do} reduced to the members the
 * directive uses ({@code outcome}, {@code branch_key}, {@code question}, {@code answer} and the free parameters of an
 * operator link). The removed {@code consultation_ids} is refused with its line and its name.
 * <p>
 * <pre>
 * scenario review-and-ask
 * start plan plan-a
 * complete_job b-0000000000000001 {"outcome":"succeeded"}
 * worker_wait reviewer                          # the protocol worker of the role reviewer waits for its task
 * worker_do ack {}                              # the worker of the most recent wait acknowledges the offer
 * worker_do reviewer submit:change {}           # the same call, naming its role
 * assert_task_outcome reviewer submitted
 * answer_question Q-001 web {"branch_key":"approve"}
 * assert_state completed
 * assert_outcome completed
 * </pre>
 * <p>
 * A directive the harness specification names but this harness does not run yet is refused by name, with its line
 * and the work package that brings it, so a script never passes by skipping a step; a word that is no directive at all
 * is refused as unknown. Every refusal is an {@link IllegalArgumentException} whose message starts with
 * {@code line <n>:}.
 *
 * @param name       the scenario's name
 * @param workers    the worker declarations, at most one per role, in the order of the script; copied
 * @param directives the steps, in the order of the script; copied
 */
// Every datum in this class is a contract: the script syntax, the directive names and the exact refusal messages.
record ScenarioScript(String name, List<ScenarioDirective.Worker> workers, List<ScenarioDirective> directives) {

    /**
     * The directives of the harness specification this harness refuses, each with the work package that brings it.
     */
    static final Map<String, String> REFUSED;

    static {
        var refused = new LinkedHashMap<String, String>();
        var links = "the offered links and pm_do (no work package yet)";
        refused.put("assert_links", links);
        refused.put("assert_skill", links);
        refused.put("assert_rejected", links);
        refused.put("do", links);
        refused.put("assert_instance_version", "plan-instance");
        refused.put("set_role_unqualified", "role-qualification");
        refused.put("operator_cli", "the operator verbs (no work package yet)");
        REFUSED = Collections.unmodifiableMap(refused);
    }

    private static final Pattern NAME = Pattern.compile("^[a-z0-9][a-z0-9-]*$");
    private static final Pattern BLANKS = Pattern.compile("\\s+");
    private static final JsonFactory JSON = new JsonFactory();

    /**
     * The JSON members a script may no longer name: the removed argument is refused with its line and its name, so a
     * legacy script never passes by having the argument ignored.
     */
    private static final Map<String, String> RETIRED_MEMBERS = Map.of(
            "consultation_ids", "a submit names no consultation; the server records the delivered ones");

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if a role is declared twice or no step is named
     */
    ScenarioScript {
        Objects.requireNonNull(name, "name");
        workers = List.copyOf(workers);
        directives = List.copyOf(directives);
        var roles = new HashSet<String>();
        for (var worker : workers) {
            if (!roles.add(worker.role())) {
                throw new IllegalArgumentException("line %d: the worker of role %s is declared twice"
                        .formatted(worker.line(), worker.role()));
            }
        }
        if (directives.isEmpty()) {
            throw new IllegalArgumentException("the scenario %s names no step".formatted(name));
        }
        requireOneFormPerRole(workers, directives);
        requireProtocolWorkerDeclarations(directives);
    }

    /**
     * A role is settled by its direct worker or by its protocol worker, never by both: the two declarations of one role
     * are refused when the script is read.
     */
    private static void requireOneFormPerRole(List<ScenarioDirective.Worker> workers,
            List<ScenarioDirective> directives) {
        for (var directive : directives) {
            if (!(directive instanceof ScenarioDirective.WorkerWait wait)) {
                continue;
            }
            for (var worker : workers) {
                if (worker.role().equals(wait.role())) {
                    throw new IllegalArgumentException(
                            "line %d: the worker of role %s is declared with worker and waits with worker_wait; a role uses one form"
                                    .formatted(Math.max(worker.line(), wait.line()), wait.role()));
                }
            }
        }
    }

    /**
     * A protocol worker's call and the assertion of its task need the role's {@code worker_wait} before them: a script
     * that never waits for the role is refused when it is read, not run.
     */
    private static void requireProtocolWorkerDeclarations(List<ScenarioDirective> directives) {
        var waited = new HashSet<String>();
        ScenarioDirective previous = null;
        for (var directive : directives) {
            switch (directive) {
                case ScenarioDirective.WorkerWait wait -> waited.add(wait.role());
                case ScenarioDirective.WorkerDo call -> requireCallTarget(call, waited);
                case ScenarioDirective.AssertWorkerState assertion when !waited.contains(assertion.role()) ->
                    throw new IllegalArgumentException(
                            "line %d: assert_worker_state names the role %s, which the script never declares with worker_wait before it"
                                    .formatted(assertion.line(), assertion.role()));
                case ScenarioDirective.KillWorker fault -> requireWaitedRole(fault.line(), fault.role(),
                        "kill_worker", waited);
                case ScenarioDirective.EndTurn fault -> requireWaitedRole(fault.line(), fault.role(), "end_turn",
                        waited);
                case ScenarioDirective.KillRelay fault -> requireWaitedRole(fault.line(), fault.role(), "kill_relay",
                        waited);
                case ScenarioDirective.StallWorker fault -> requireWaitedRole(fault.line(), fault.role(),
                        "stall_worker", waited);
                case ScenarioDirective.AssertRefused assertion -> requireProtocolCall(assertion, previous);
                default -> {
                    // every other directive names no protocol worker
                }
            }
            previous = directive;
        }
    }

    /** A call's role must have waited before it; a call with no role must follow any wait. */
    private static void requireCallTarget(ScenarioDirective.WorkerDo call, Set<String> waited) {
        var role = call.call().role();
        if (role == null && waited.isEmpty()) {
            throw new IllegalArgumentException(
                    "line %d: worker_do names no role, and no worker_wait precedes it".formatted(call.line()));
        }
        if (role != null && !waited.contains(role)) {
            throw new IllegalArgumentException(
                    "line %d: worker_do names the role %s, which the script never declares with worker_wait before it"
                            .formatted(call.line(), role));
        }
    }

    /** A fault's role must have waited before it: the fault acts on the role's protocol worker. */
    private static void requireWaitedRole(int line, String role, String directive, Set<String> waited) {
        if (!waited.contains(role)) {
            throw new IllegalArgumentException(
                    "line %d: %s names the role %s, which the script never declares with worker_wait before it"
                            .formatted(line, directive, role));
        }
    }

    /**
     * {@code assert_refused} asserts the refusal of the {@code worker_do} directly before it, which must be one of the
     * protocol's: the runner lets a refusal pass only when the next step asserts it.
     */
    private static void requireProtocolCall(ScenarioDirective.AssertRefused assertion, ScenarioDirective previous) {
        if (!(previous instanceof ScenarioDirective.WorkerDo call)) {
            throw new IllegalArgumentException(
                    "line %d: assert_refused must directly follow the worker_do whose refusal it asserts"
                            .formatted(assertion.line()));
        }
        if (!isProtocolCall(call)) {
            throw new IllegalArgumentException(
                    "line %d: assert_refused asserts the last worker_do's refusal, but that call makes no call of the task protocol"
                            .formatted(assertion.line()));
        }
    }

    /** @return whether the call goes to the task protocol (a consultation and an answer go to the service) */
    private static boolean isProtocolCall(ScenarioDirective.WorkerDo call) {
        return switch (call.call().action()) {
            case ScenarioDirective.Action.Ack() -> true;
            case ScenarioDirective.Action.Infeasible() -> true;
            case ScenarioDirective.Action.Submit submit -> !"answer".equals(submit.kind());
            case ScenarioDirective.Action.Consult(_) -> false;
        };
    }

    /**
     * @param role the role
     * @return the declaration of the role's scripted worker, if the script declares one
     */
    Optional<ScenarioDirective.Worker> worker(String role) {
        return workers.stream().filter(worker -> worker.role().equals(role)).findFirst();
    }

    /**
     * Reads a scenario script from its text.
     *
     * @param text the text of the script
     * @return the script
     * @throws NullPointerException     if the text is {@code null}
     * @throws IllegalArgumentException if the text is not a script this harness runs; the message names the line
     */
    static ScenarioScript read(String text) {
        Objects.requireNonNull(text, "text");
        String name = null;
        var workers = new ArrayList<ScenarioDirective.Worker>();
        var directives = new ArrayList<ScenarioDirective>();
        var lines = text.lines().toList();
        for (var index = 0; index < lines.size(); index++) {
            var number = index + 1;
            var content = withoutComment(lines.get(index)).strip();
            if (content.isEmpty()) {
                continue;
            }
            var line = Line.of(number, content);
            if (name == null) {
                name = scenarioName(line);
            } else if ("worker".equals(line.word())) {
                workers.add(worker(line));
            } else {
                directives.add(directive(line));
            }
        }
        if (name == null) {
            throw new IllegalArgumentException("the script names no scenario: its first line is scenario <name>");
        }
        return new ScenarioScript(name, workers, directives);
    }

    private static String scenarioName(Line line) {
        if (!"scenario".equals(line.word())) {
            throw line.refused("a script starts with scenario <name>, not with '%s'".formatted(line.word()));
        }
        line.requireNoJson();
        line.requireArity(1, "scenario <name>");
        var name = line.args().getFirst();
        if (!NAME.matcher(name).matches()) {
            throw line.refused("the scenario name does not match ^[a-z0-9][a-z0-9-]*$: " + name);
        }
        return name;
    }

    private static ScenarioDirective.Worker worker(Line line) {
        line.requireNoJson();
        if (line.args().size() < 2) {
            throw line.refused("missing argument: worker <role> <task outcome>...");
        }
        var args = line.args();
        return line.build(() -> new ScenarioDirective.Worker(line.number(), args.getFirst(),
                args.subList(1, args.size())));
    }

    /**
     * The directives whose JSON-shaped argument is read with its scalar members. Every other directive refuses an
     * argument of that shape, so a directive added here is the one place its JSON members are admitted.
     */
    static final Set<String> JSON_SHAPED_ARGUMENT = Set.of("complete_job", "answer_question", "operator_do",
            "worker_do");

    private static ScenarioDirective directive(Line line) {
        var word = line.word();
        if ("scenario".equals(word)) {
            throw line.refused("a script names one scenario, on its first line");
        }
        if (REFUSED.containsKey(word)) {
            throw line.refused("'%s' is not supported by this harness yet; it arrives with %s"
                    .formatted(word, REFUSED.get(word)));
        }
        if (line.json() != null && !JSON_SHAPED_ARGUMENT.contains(word)) {
            throw line.refused("%s takes no JSON argument".formatted(word));
        }
        return switch (word) {
            case "start" -> start(line);
            case "assert_state" -> {
                line.requireArity(1, "assert_state <state id>");
                yield line.build(() -> new ScenarioDirective.AssertState(line.number(), line.args().getFirst()));
            }
            case "assert_outcome" -> {
                line.requireArity(1, "assert_outcome <outcome>");
                yield line.build(() -> new ScenarioDirective.AssertOutcome(line.number(), line.args().getFirst()));
            }
            case "complete_job" -> {
                line.requireArity(1, "complete_job <job id> {\"outcome\":\"<fate>\"}");
                var fate = line.jsonMember("outcome");
                yield line.build(() -> new ScenarioDirective.CompleteJob(line.number(), line.args().getFirst(), fate));
            }
            case "answer_question" -> {
                line.requireArity(2, "answer_question <question id> <channel> {\"branch_key\":\"<key>\"}");
                var branchKey = line.jsonMember("branch_key");
                yield line.build(() -> new ScenarioDirective.AnswerQuestion(line.number(), line.args().getFirst(),
                        line.args().get(1), branchKey));
            }
            case "assert_task_outcome" -> {
                line.requireArity(2, "assert_task_outcome <role> <task outcome>");
                yield line.build(() -> new ScenarioDirective.AssertTaskOutcome(line.number(), line.args().getFirst(),
                        line.args().get(1)));
            }
            case "operator_do" -> {
                line.requireArity(2, "operator_do <link> <channel> {\"<name>\":\"<value>\"}");
                var parameters = line.jsonMembers();
                yield line.build(() -> new ScenarioDirective.OperatorDo(line.number(), line.args().getFirst(),
                        line.args().get(1), parameters));
            }
            case "worker_wait" -> {
                line.requireArity(1, "worker_wait <role>");
                yield line.build(() -> new ScenarioDirective.WorkerWait(line.number(), line.args().getFirst()));
            }
            case "kill_worker" -> roleFault(line, "kill_worker <role>", ScenarioDirective.KillWorker::new);
            case "end_turn" -> roleFault(line, "end_turn <role>", ScenarioDirective.EndTurn::new);
            case "kill_relay" -> roleFault(line, "kill_relay <role>", ScenarioDirective.KillRelay::new);
            case "stall_worker" -> {
                line.requireArity(2, "stall_worker <role> <seconds>");
                var role = line.args().getFirst();
                var seconds = seconds(line, line.args().get(1));
                yield line.build(() -> new ScenarioDirective.StallWorker(line.number(), role, seconds));
            }
            case "restart_runtime" -> {
                line.requireArity(0, "restart_runtime");
                yield line.build(() -> new ScenarioDirective.RestartRuntime(line.number()));
            }
            case "worker_do" -> workerDo(line);
            case "assert_worker_state" -> {
                line.requireArity(2, "assert_worker_state <role> <state>");
                yield line.build(() -> new ScenarioDirective.AssertWorkerState(line.number(), line.args().getFirst(),
                        line.args().get(1)));
            }
            case "assert_refused" -> {
                line.requireArity(1, "assert_refused <reason>");
                yield line.build(() -> new ScenarioDirective.AssertRefused(line.number(), line.args().getFirst()));
            }
            default -> throw line.refused("'%s' is no directive".formatted(word));
        };
    }

    /** The worker's call: its target and action, and the JSON-shaped argument it may carry. */
    private static ScenarioDirective workerDo(Line line) {
        var form = "worker_do [<role>] ack | submit:<kind> {…} | infeasible | consult:<role> {…}";
        if (line.args().isEmpty()) {
            throw line.refused("missing argument: " + form);
        }
        if (line.args().size() > 2) {
            throw line.refused("surplus argument '%s': %s".formatted(line.args().get(2), form));
        }
        var arguments = line.jsonMembers();
        if (line.args().size() == 1) {
            var word = line.args().getFirst();
            return line.build(() -> new ScenarioDirective.WorkerDo(line.number(),
                    new ScenarioDirective.Call(null, action(word), arguments)));
        }
        var role = line.args().getFirst();
        var word = line.args().get(1);
        return line.build(() -> new ScenarioDirective.WorkerDo(line.number(),
                new ScenarioDirective.Call(role, action(word), arguments)));
    }

    /** Reads a fault directive that names only the role of its protocol worker. */
    private static ScenarioDirective roleFault(Line line, String form, RoleDirective directive) {
        line.requireArity(1, form);
        var role = line.args().getFirst();
        return line.build(() -> directive.of(line.number(), role));
    }

    /**
     * @param line   the line of the directive
     * @param value  the argument that names a number of seconds
     * @return the seconds
     */
    private static int seconds(Line line, String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException _) {
            throw line.refused("'%s' is no number of seconds".formatted(value));
        }
    }

    /** A fault directive that names one role. */
    @FunctionalInterface
    private interface RoleDirective {

        /**
         * @param line the line of the script
         * @param role the role
         * @return the directive
         */
        ScenarioDirective of(int line, String role);
    }

    private static ScenarioDirective.Action action(String word) {
        if ("ack".equals(word)) {
            return new ScenarioDirective.Action.Ack();
        }
        if ("infeasible".equals(word)) {
            return new ScenarioDirective.Action.Infeasible();
        }
        if (word.startsWith("submit:")) {
            return new ScenarioDirective.Action.Submit(word.substring("submit:".length()));
        }
        if (word.startsWith("consult:")) {
            return new ScenarioDirective.Action.Consult(word.substring("consult:".length()));
        }
        throw new IllegalArgumentException(
                "'%s' is no worker action: ack, submit:<kind>, infeasible or consult:<role>".formatted(word));
    }

    private static ScenarioDirective start(Line line) {
        if (line.args().isEmpty()) {
            throw line.refused("missing argument: start <plan|epic> <scope id> or start workspace");
        }
        var scope = Arrays.stream(JournalScopeType.values())
                .filter(type -> type != JournalScopeType.LESSONS)
                .filter(type -> type.wireName().equals(line.args().getFirst()))
                .findFirst()
                .orElseThrow(() -> line.refused("'%s' is no scope a scenario starts: plan, epic or workspace"
                        .formatted(line.args().getFirst())));
        line.requireArity(scope.scopeIdRequired() ? 2 : 1,
                scope.scopeIdRequired() ? "start %s <scope id>".formatted(scope.wireName()) : "start workspace");
        var scopeId = scope.scopeIdRequired() ? line.args().get(1) : null;
        return line.build(() -> new ScenarioDirective.Start(line.number(), scope, scopeId));
    }

    /** @return the line without a comment: everything from a {@code #} outside a quoted string on */
    private static String withoutComment(String line) {
        var quoted = false;
        for (var i = 0; i < line.length(); i++) {
            var c = line.charAt(i);
            if (quoted && c == '\\') {
                i++;
            } else if (c == '"') {
                quoted = !quoted;
            } else if (c == '#' && !quoted) {
                return line.substring(0, i);
            }
        }
        return line;
    }

    /**
     * One line of the script, split into its directive word, its blank-separated arguments and its JSON-shaped
     * argument, which starts at the first opening brace.
     */
    private record Line(int number, String word, List<String> args, String json) {

        static Line of(int number, String content) {
            var brace = content.indexOf('{');
            var head = brace < 0 ? content : content.substring(0, brace).strip();
            var json = brace < 0 ? null : content.substring(brace);
            if (head.isEmpty()) {
                throw new IllegalArgumentException("line %d: a line starts with a directive".formatted(number));
            }
            var words = List.of(BLANKS.split(head));
            return new Line(number, words.getFirst(), words.subList(1, words.size()), json);
        }

        IllegalArgumentException refused(String reason) {
            return new IllegalArgumentException("line %d: %s".formatted(number, reason));
        }

        void requireArity(int arity, String form) {
            if (args.size() < arity) {
                throw refused("missing argument: " + form);
            }
            if (args.size() > arity) {
                throw refused("surplus argument '%s': %s".formatted(args.get(arity), form));
            }
        }

        void requireNoJson() {
            if (json != null) {
                throw refused("%s takes no JSON argument".formatted(word));
            }
        }

        /** Builds a directive, giving a refusal of its values the line. */
        <T> T build(Supplier<T> directive) {
            try {
                return directive.get();
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("line %d: %s".formatted(number, e.getMessage()), e);
            }
        }

        /**
         * @param member the member of the JSON-shaped argument the directive uses
         * @return its string value; other scalar members are not used
         */
        String jsonMember(String member) {
            if (json == null) {
                throw refused("missing argument: %s takes {\"%s\":\"…\"}".formatted(word, member));
            }
            var members = jsonMembers();
            if (!members.containsKey(member)) {
                throw refused("missing argument: the JSON member '%s'".formatted(member));
            }
            return members.get(member);
        }

        /**
         * @return the scalar members of the JSON-shaped argument; empty when the directive carries none
         */
        Map<String, String> jsonMembers() {
            var members = new LinkedHashMap<String, String>();
            if (json == null) {
                return Map.copyOf(members);
            }
            try (var parser = JSON.createParser(json)) {
                if (parser.nextToken() != JsonToken.START_OBJECT) {
                    throw refused("the JSON argument is no object");
                }
                while (parser.nextToken() == JsonToken.FIELD_NAME) {
                    var key = parser.currentName();
                    if (RETIRED_MEMBERS.containsKey(key)) {
                        throw refused("the JSON member '%s' is retired: %s".formatted(key, RETIRED_MEMBERS.get(key)));
                    }
                    var value = parser.nextToken();
                    if (value == null || value.isStructStart()) {
                        throw refused("the JSON member '%s' is no scalar".formatted(key));
                    }
                    members.put(key, parser.getText());
                }
                if (parser.currentToken() != JsonToken.END_OBJECT || parser.nextToken() != null) {
                    throw refused("the JSON argument is not one object");
                }
            } catch (IOException e) {
                var reason = e instanceof JsonProcessingException malformed ? malformed.getOriginalMessage()
                        : e.getMessage();
                throw refused("the JSON argument is malformed: " + reason);
            }
            return Map.copyOf(members);
        }
    }
}
