/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dsl;

import java.io.Serial;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.EffectiveConfigKey;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.workflow.ast.CallValue;
import de.planmarshall.workflow.ast.ConfigCondition;
import de.planmarshall.workflow.ast.DecisionDeclaration;
import de.planmarshall.workflow.ast.GuardExpr;
import de.planmarshall.workflow.ast.GuardSpec;
import de.planmarshall.workflow.ast.InstanceHeader;
import de.planmarshall.workflow.ast.LinkAction;
import de.planmarshall.workflow.ast.LinkForm;
import de.planmarshall.workflow.ast.LinkRelation;
import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.ParamSpec;
import de.planmarshall.workflow.ast.ParamType;
import de.planmarshall.workflow.ast.ReservedKeywords;
import de.planmarshall.workflow.ast.ResultGuard;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateMigration;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.StepCompletion;
import de.planmarshall.workflow.ast.StepCompletionStatus;
import de.planmarshall.workflow.ast.TerminalOutcome;
import de.planmarshall.workflow.ast.UnitFrontmatter;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.ValueDeclaration;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;

/**
 * The recursive-descent parser of the workflow language (PM-IMPL-5, PM-WF-16): it reads one unit into the immutable
 * tree of {@link de.planmarshall.workflow.ast}. The definition, a {@code declare} line, a {@code decide} line, a state,
 * a state migration, a link, a link parameter, an outcome transition and a step completion
 * carry the {@link SourceLocation} they were read at; every other node carries none.
 * <p>
 * It reads the frontmatter first, through {@link UnitFrontmatterReader} (a missing or refused frontmatter is a
 * {@link RefusalRule#FRONTMATTER} refusal), then the body from the line after the closing {@code ---}: the unit
 * header, the optional {@code instance} line of a plan instance, the {@code scope} clause (with the {@code result}
 * declaration of a sub-workflow), the {@code declare} and {@code decide} lines, either one
 * {@code start} line or one or more {@code entry <name> -> <state>} bindings, the {@code migrate} lines, and every
 * state form with its links, guards, transitions, result guards and step completions; a {@code call} may name the
 * callee's entry with {@code entry <name>}. A {@code link} clause without a form takes the relation's default form.
 * The keyword {@code entry} is positional, not reserved, so {@code setup.entry} stays a state identifier. The inputs of
 * a sub-workflow are the {@code input} declarations of its frontmatter; a body {@code param} declaration is not part of
 * the grammar and is refused, naming the frontmatter keys that replace it.
 * <p>
 * It refuses, and the first refusal wins: a frontmatter outside its closed format or field rules, a structural
 * violation of the grammar (among them a body with both a {@code start} line and entry bindings, or with neither), a
 * reserved keyword where the grammar expects an outcome name, a parameter name, an entity kind, a role name, or a
 * segment of a state, primitive or configuration key identifier, a unit without a {@code scope} clause, a duplicate
 * identifier in the file (a state, a {@code declare} name, a decision kind, a parameter, an entry bound twice, a value
 * repeated in a list value or an {@code enum[...]} type), and an {@code instance} line that is no instance header. A
 * refusal is returned as a {@link ParseResult.Refused}; no exception escapes {@link #parse}.
 * <p>
 * The parser never compares the entry bindings with the entries the frontmatter declares: that the two match, and
 * which of {@code start} and the bindings a unit must declare, are interface rules the verifier checks.
 * <p>
 * The keywords of a scope, a link relation, a link form, a step completion and an outcome class are the lower-case
 * names of the constants of {@link WorkflowScope}, {@link LinkRelation}, {@link LinkForm},
 * {@link StepCompletionStatus} and {@link OutcomeClass}, read off the enumerations as the printer writes them. The
 * decision kinds a {@code decide} line admits are {@link DecisionDeclaration#DECISION_KINDS}.
 * <p>
 * The {@code derived_from <n>} clause of the header is recorded in {@link WorkflowDefinition#derivedFrom()} as
 * {@code {<unit id> -> n}}. It is admitted only in a {@link UnitOrigin#PROJECT} unit: a default unit derives from
 * nothing, so the clause is refused there, and a revision of zero is refused for every origin.
 * <p>
 * The parser checks the grammar alone. The static verification rules of a unit, among them the reachability,
 * call-site and link-form rules, are checked by {@link de.planmarshall.workflow.verify.WorkflowValidator}; a project
 * unit of the type {@code instance} that replaces a default unit is refused by the general invariant {@code INV-GEN-1}
 * ({@code GeneralInvariants} of {@code workflow.verify}).
 *
 * @since 0.1
 */
public final class WorkflowParser {

    private static final String ARROW = "->";
    private static final String COMMA = ",";
    private static final String DOT = ".";
    private static final String EQUALS = "=";
    private static final String COLON = ":";
    private static final String OPEN_BRACKET = "[";
    private static final String CLOSE_BRACKET = "]";
    private static final String OPEN_PAREN = "(";
    private static final String CLOSE_PAREN = ")";
    private static final String KEYWORD_SCOPE = GrammarClause.SCOPE.keyword();
    private static final String KEYWORD_START = GrammarClause.START.keyword();
    private static final String KEYWORD_ENTRY = GrammarClause.ENTRY.keyword();
    private static final String KEYWORD_RESULT = GrammarClause.RESULT.keyword();
    private static final String KEYWORD_DECLARE = GrammarClause.DECLARE.keyword();
    private static final String KEYWORD_COMPOSITE_JOB = GrammarClause.COMPOSITE_JOB.keyword();
    private static final String KEYWORD_QUESTION = GrammarClause.QUESTION.keyword();
    private static final String KEYWORD_CONSULT = GrammarClause.CONSULT.keyword();
    private static final String KEYWORD_SCHEMA = "schema";
    private static final String KEYWORD_GUARD = GrammarClause.GUARD.keyword();
    private static final String KEYWORD_LINK = GrammarClause.LINK.keyword();
    private static final String KEYWORD_STATE = GrammarClause.STATE.keyword();
    private static final String KEYWORD_LIST = "list";
    private static final String KEYWORD_EACH = GrammarClause.EACH.keyword();
    private static final String KEYWORD_NOT = GrammarClause.NOT.keyword();
    private static final String KEYWORD_MIGRATE = GrammarClause.MIGRATE.keyword();
    private static final String KEYWORD_DECIDE = GrammarClause.DECIDE.keyword();
    private static final String KEYWORD_TERMINAL = GrammarClause.TERMINAL.keyword();
    private static final String KEYWORD_SKILL = GrammarClause.SKILL.keyword();
    private static final String KEYWORD_FACTS = GrammarClause.FACTS.keyword();
    private static final String KEYWORD_FILLS = GrammarClause.FILLS.keyword();
    private static final String KEYWORD_ASK = GrammarClause.ASK.keyword();
    private static final String KEYWORD_FRESH = GrammarClause.FRESH.keyword();
    private static final String KEYWORD_AUTO = GrammarClause.AUTO.keyword();
    private static final String KEYWORD_JOB = GrammarClause.JOB.keyword();
    private static final String KEYWORD_CALL = GrammarClause.CALL.keyword();
    private static final String KEYWORD_DO = GrammarClause.DO.keyword();
    private static final String KEYWORD_DEPENDS_ON_CONFIG = GrammarClause.DEPENDS_ON_CONFIG.keyword();
    private static final String KEYWORD_AND = GrammarClause.AND.keyword();
    private static final String KEYWORD_OR = GrammarClause.OR.keyword();
    private static final String KEYWORD_DERIVED_FROM = GrammarClause.DERIVED_FROM.keyword();
    private static final String KEYWORD_LLM = GrammarClause.LLM.keyword();

    private static final String KEYWORD_SECRET = "secret";
    private static final String EXPECTED_BUT_FOUND = "expected %s but found '%s'";
    private static final String EXPECTED_BUT_UNIT_ENDS = "expected %s but the unit ends";
    private static final String PARAMETER_DECLARED_TWICE = "the parameter '%s' is declared twice";
    private static final String EXPECTATION_PARAMETER_NAME = "a parameter name";

    static final Set<String> RESERVED_KEYWORDS = ReservedKeywords.ALL;

    /**
     * The file stems of the effective configuration keys. A {@code config_key}'s first segment is one of them, so it is
     * no statement keyword and the reserved-keyword rule does not apply to it; any other first segment is checked like
     * every later one.
     */
    static final Set<String> CONFIG_KEY_STEMS = EffectiveConfigKey.stems();

    /** The name the parser uses for a configuration key in its diagnostics. */
    private static final String CONFIGURATION_KEY = "a configuration key";

    private static final Set<String> DECISION_KINDS = Set.copyOf(DecisionDeclaration.DECISION_KINDS);

    /**
     * The question classes the DSL admits, derived from the record's enum and its wire names: the enum is the closed
     * vocabulary of the question schema (PM-WF-12), while the verifier's {@code QuestionClassRegistry} is an extensible
     * set of resolution outcomes, not the parser's vocabulary.
     */
    private static final Set<String> QUESTION_CLASSES = Arrays.stream(QuestionRecord.QuestionClass.values())
            .map(QuestionRecord.QuestionClass::wireName)
            .collect(Collectors.toUnmodifiableSet());

    private static final Set<String> BODY_KEYWORDS = Set.of(KEYWORD_AUTO, KEYWORD_JOB, KEYWORD_COMPOSITE_JOB,
            KEYWORD_CALL, KEYWORD_QUESTION, KEYWORD_LINK);

    private static final Pattern PARAM_NAME = Pattern.compile("[a-z][a-z0-9_]*");
    private static final Pattern SEGMENT = Pattern.compile("[a-z][a-z0-9-]*");
    private static final Pattern POSITIVE_INT = Pattern.compile("[1-9]\\d*");

    /** The deepest nesting of parentheses a guard may have; it bounds the recursion of the parser. */
    private static final int MAX_GUARD_DEPTH = 32;

    private final String resourceName;
    private final List<WorkflowLexer.Line> lines;
    /** The 1-based line the body starts at, the line after the closing {@code ---} of the frontmatter. */
    private final int bodyLine;
    private int index;

    private WorkflowParser(String resourceName, List<WorkflowLexer.Line> lines, int bodyLine) {
        this.resourceName = resourceName;
        this.lines = lines;
        this.bodyLine = bodyLine;
    }

    /**
     * Parses one unit.
     *
     * @param resourceName the resource the unit is read from, named in every source location and diagnostic
     * @param source       the text of the unit
     * @param origin       whether the unit is compiled into the binary or owned by the project
     * @return the tree of the unit, or the first refusal
     */
    public static ParseResult parse(String resourceName, String source, UnitOrigin origin) {
        Objects.requireNonNull(resourceName, "resourceName");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(origin, "origin");
        var read = UnitFrontmatterReader.read(resourceName, source);
        if (read instanceof UnitFrontmatterReader.Result.Refused(var diagnostic)) {
            return new ParseResult.Refused(diagnostic);
        }
        var frontmatter = (UnitFrontmatterReader.Result.Read) read;
        var bodyLines = WorkflowLexer.tokenize(source).stream()
                .filter(line -> line.number() >= frontmatter.bodyLine()).toList();
        var parser = new WorkflowParser(resourceName, bodyLines, frontmatter.bodyLine());
        try {
            return new ParseResult.Parsed(parser.parseUnit(frontmatter.frontmatter(), origin));
        } catch (Refusal refusal) {
            return new ParseResult.Refused(new Diagnostic(refusal.rule, resourceName, refusal.line, refusal.column,
                    refusal.getMessage()));
        }
    }

    private WorkflowDefinition parseUnit(UnitFrontmatter frontmatter, UnitOrigin origin) {
        var header = statement("workflow", "the unit header 'workflow <id> version <n> format <n>'");
        var location = location(header.first());
        var id = stateId(header);
        header.expect("version");
        var version = positiveInt(header);
        header.expect("format");
        var formatVersion = positiveInt(header);
        var derivedFrom = parseDerivedFrom(header, id, origin);
        header.expectEnd();
        @Nullable InstanceHeader instance = nextStatementIs("instance") ? parseInstance() : null;
        var scope = parseScope();
        if (nextStatementIs("param")) {
            throw refuse(RefusalRule.STRUCTURE, firstOfNextLine(),
                    "a body 'param' declaration is not part of the grammar; declare the input in the frontmatter with"
                            + " the keys 'input' and 'input_type'");
        }
        @Nullable String resultSchema = null;
        if (scope == WorkflowScope.SUBWORKFLOW && nextStatementIs(KEYWORD_RESULT)) {
            resultSchema = parseResult();
        }
        var declarations = new LinkedHashMap<String, ValueDeclaration>();
        var decisions = new LinkedHashMap<String, DecisionDeclaration>();
        parseDeclarations(declarations, decisions);
        @Nullable String startState = null;
        var entryBindings = new LinkedHashMap<String, WorkflowDefinition.EntryBinding>();
        if (nextStatementIs(KEYWORD_START)) {
            var start = nextLine();
            start.next("the keyword 'start'");
            startState = stateId(start);
            start.expectEnd();
            if (nextStatementIs(KEYWORD_ENTRY)) {
                throw refuse(RefusalRule.STRUCTURE, firstOfNextLine(),
                        "a unit declares a 'start' line or binds its entries, never both");
            }
        } else if (nextStatementIs(KEYWORD_ENTRY)) {
            do {
                parseEntryBinding(entryBindings);
            } while (nextStatementIs(KEYWORD_ENTRY));
            if (nextStatementIs(KEYWORD_START)) {
                throw refuse(RefusalRule.STRUCTURE, firstOfNextLine(),
                        "a unit binds its entries or declares a 'start' line, never both");
            }
        } else {
            throw refuseExpected("the 'start <state>' line or an 'entry <name> -> <state>' line");
        }
        var migrations = new ArrayList<StateMigration>();
        while (nextStatementIs(KEYWORD_MIGRATE)) {
            migrations.add(parseMigration());
        }
        var states = new LinkedHashMap<String, StateNode>();
        do {
            parseState(states);
        } while (hasLine());
        return new WorkflowDefinition(frontmatter, id, version, scope, resultSchema, instance, declarations,
                decisions, formatVersion, origin, derivedFrom, startState, entryBindings, migrations, states,
                location);
    }

    /** Reads one {@code entry <name> -> <state>} line, refusing an entry name bound twice. */
    private void parseEntryBinding(Map<String, WorkflowDefinition.EntryBinding> entryBindings) {
        var line = nextLine();
        var keyword = line.next("the keyword 'entry'");
        var name = identifier(line, "an entry name");
        if (entryBindings.containsKey(name.text())) {
            throw refuse(RefusalRule.DUPLICATE_ID, name, "the entry '%s' is bound twice", name.text());
        }
        line.expect(ARROW);
        var stateId = stateId(line);
        line.expectEnd();
        entryBindings.put(name.text(), new WorkflowDefinition.EntryBinding(stateId, location(keyword)));
    }

    /**
     * Reads the optional {@code derived_from <n>} clause of the header into the map {@code {<unit id> -> n}}. The
     * revision must be positive for every origin; the clause is refused on a {@link UnitOrigin#DEFAULT} unit, which
     * derives from nothing.
     */
    private Map<String, Integer> parseDerivedFrom(LineCursor header, String id, UnitOrigin origin) {
        if (!header.hasNext() || !header.peek().is(KEYWORD_DERIVED_FROM)) {
            return Map.of();
        }
        var keyword = header.next("the keyword 'derived_from'");
        var revision = positiveInt(header);
        if (origin == UnitOrigin.DEFAULT) {
            throw refuse(RefusalRule.STRUCTURE, keyword,
                    "'derived_from' is admitted only in a project unit, but '%s' is parsed as a default unit", id);
        }
        return Map.of(id, revision);
    }

    /** Reads the {@code instance} line; the caller has seen that the next statement is one. */
    private InstanceHeader parseInstance() {
        var line = nextLine();
        var keyword = line.next("the keyword 'instance'");
        if (line.hasNext() && line.peek().kind() == Token.Kind.INVALID && line.peek().text().startsWith("U+")) {
            throw refuse(RefusalRule.STRUCTURE, line.peek(),
                    "the instance line holds the hidden character '%s'", line.peek().text());
        }
        if (!line.hasNext() || line.peek().kind() != Token.Kind.JSON) {
            throw refuse(RefusalRule.INSTANCE_HEADER, keyword, "the instance line carries no JSON object");
        }
        var json = line.next("the instance header");
        try {
            return InstanceHeaderReader.read(json.text());
        } catch (InstanceHeaderReader.HeaderRefusal refusal) {
            var column = json.column() + refusal.column().orElse(1) - 1;
            throw refuse(RefusalRule.INSTANCE_HEADER, json.line(), column, refusal.getMessage());
        }
    }

    private WorkflowScope parseScope() {
        if (!nextStatementIs(KEYWORD_SCOPE)) {
            if (hasLine()) {
                throw refuse(RefusalRule.MISSING_SCOPE, lines.get(index).tokens().getFirst(),
                        "the unit declares no scope clause; found '%s'", lines.get(index).tokens().getFirst().text());
            }
            throw refuseAtEnd(RefusalRule.MISSING_SCOPE, "the unit declares no scope clause");
        }
        var line = nextLine();
        line.next("the keyword 'scope'");
        var scope = keyword(line, WorkflowScope.class, "a scope");
        line.expectEnd();
        return scope;
    }

    /** Reads the {@code result schema[...]} line; the caller has seen that the next statement is one. */
    private String parseResult() {
        var line = nextLine();
        line.next("the keyword 'result'");
        line.expect(KEYWORD_SCHEMA);
        var schemaName = schemaName(line);
        line.expectEnd();
        return schemaName;
    }

    private void parseDeclarations(Map<String, ValueDeclaration> declarations,
            Map<String, DecisionDeclaration> decisions) {
        while (nextStatementIs(KEYWORD_DECLARE) || nextStatementIs(KEYWORD_DECIDE)) {
            var line = nextLine();
            var keyword = line.next("'declare' or 'decide'");
            if (keyword.is(KEYWORD_DECLARE)) {
                var name = paramName(line);
                if (declarations.containsKey(name.text())) {
                    throw refuse(RefusalRule.DUPLICATE_ID, name, PARAMETER_DECLARED_TWICE, name.text());
                }
                line.expect(EQUALS);
                declarations.put(name.text(), new ValueDeclaration(callValue(line), location(keyword)));
            } else {
                var kind = line.next("a decision kind");
                if (kind.kind() != Token.Kind.IDENT || !DECISION_KINDS.contains(kind.text())) {
                    throw refuse(RefusalRule.STRUCTURE, kind, EXPECTED_BUT_FOUND, "a decision kind", kind.text());
                }
                if (decisions.containsKey(kind.text())) {
                    throw refuse(RefusalRule.DUPLICATE_ID, kind, "the decision kind '%s' is declared twice",
                            kind.text());
                }
                line.expect(ARROW);
                decisions.put(kind.text(), decision(line, location(keyword)));
            }
            line.expectEnd();
        }
    }

    private DecisionDeclaration decision(LineCursor line, SourceLocation location) {
        var mode = line.next("'ask' or 'quorum'");
        if (mode.is(KEYWORD_ASK)) {
            return new DecisionDeclaration.Ask(location);
        }
        if (!mode.is(GrammarClause.QUORUM.keyword())) {
            throw refuse(RefusalRule.STRUCTURE, mode, EXPECTED_BUT_FOUND, "'ask' or 'quorum'", mode.text());
        }
        line.expect(OPEN_PAREN);
        var roles = new ArrayList<String>();
        roles.add(roleName(line));
        line.expect(COMMA);
        while (!line.hasNext() || line.peek().kind() != Token.Kind.INT) {
            roles.add(roleName(line));
            line.expect(COMMA);
        }
        var score = positiveInt(line);
        line.expect(CLOSE_PAREN);
        return new DecisionDeclaration.Quorum(roles, score, location);
    }

    private StateMigration parseMigration() {
        var line = nextLine();
        var keyword = line.next("the keyword 'migrate'");
        var oldStateId = stateId(line);
        line.expect(ARROW);
        var newStateId = stateId(line);
        line.expectEnd();
        return new StateMigration(oldStateId, newStateId, location(keyword));
    }

    private void parseState(Map<String, StateNode> states) {
        var line = statement(KEYWORD_STATE, "a state");
        var keyword = line.first();
        var idToken = line.hasNext() ? line.peek() : keyword;
        var id = stateId(line);
        if (states.containsKey(id)) {
            throw refuse(RefusalRule.DUPLICATE_ID, idToken, "the state '%s' is declared twice", id);
        }
        @Nullable TerminalOutcome terminal = null;
        if (line.consumeIf(KEYWORD_TERMINAL)) {
            var outcome = outcomeName(line);
            var outcomeClass = keyword(line, OutcomeClass.class, "an outcome class");
            terminal = new TerminalOutcome(outcome, outcomeClass);
        }
        line.expectEnd();
        @Nullable String skillPath = nextStatementIs(KEYWORD_SKILL) ? parseSkill() : null;
        @Nullable String factsPrimitiveId = nextStatementIs(KEYWORD_FACTS) ? parseFacts() : null;
        StateNode.Fills fills = nextStatementIs(KEYWORD_FILLS) ? parseFills() : null;
        StateBehavior behavior = terminal != null ? new StateBehavior.TerminalState() : parseBody();
        states.put(id, new StateNode(id, terminal, skillPath, factsPrimitiveId, fills, behavior, location(keyword)));
    }

    /** Reads the {@code skill} line; the caller has seen that the next statement is one. */
    private String parseSkill() {
        var line = nextLine();
        line.next("the keyword 'skill'");
        line.expect("pm");
        var path = new StringBuilder("pm");
        do {
            line.expect("/");
            path.append('/').append(identifier(line, "a segment of the skill path").text());
        } while (line.hasNext() && line.peek().is("/"));
        line.expectEnd();
        return path.toString();
    }

    /** Reads the {@code facts} line; the caller has seen that the next statement is one. */
    private String parseFacts() {
        var line = nextLine();
        line.next("the keyword 'facts'");
        var primitive = primitiveId(line);
        line.expectEnd();
        return primitive;
    }

    /** Reads the {@code fills slot.<name> from <param>} line; the caller has seen that the next statement is one. */
    private StateNode.Fills parseFills() {
        var line = nextLine();
        line.next("the keyword 'fills'");
        line.expect("slot");
        line.expect(DOT);
        var slotName = paramName(line);
        line.expect("from");
        var fromParam = paramName(line);
        line.expectEnd();
        return new StateNode.Fills(slotName.text(), fromParam.text());
    }

    private StateBehavior parseBody() {
        if (!hasLine() || !BODY_KEYWORDS.contains(firstOfNextLine().text())
                || firstOfNextLine().kind() != Token.Kind.IDENT) {
            throw refuseExpected("a state body (auto, job, composite_job, call, question or link)");
        }
        return switch (firstOfNextLine().text()) {
            case "auto" -> parseAuto();
            case "job", "composite_job" -> parseJob();
            case "call" -> parseCall();
            case "question" -> parseQuestion();
            default -> new StateBehavior.InteractiveLinks(parseLinks(true));
        };
    }

    private StateBehavior parseAuto() {
        var line = nextLine();
        line.next("the keyword 'auto'");
        var primitive = primitiveId(line);
        line.expectEnd();
        return new StateBehavior.AutoStep(primitive, parseTransitions());
    }

    private StateBehavior parseJob() {
        var line = nextLine();
        var keyword = line.next("'job' or 'composite_job'");
        if (keyword.is(KEYWORD_JOB) && line.hasNext() && line.peek().is(KEYWORD_LLM) && !line.peekIs(1, DOT)) {
            return parseModelJob(line);
        }
        var primitive = primitiveId(line);
        line.expectEnd();
        return new StateBehavior.JobStep(primitive, keyword.is(KEYWORD_COMPOSITE_JOB), parseTransitions());
    }

    private StateBehavior parseModelJob(LineCursor line) {
        line.expect(KEYWORD_LLM);
        var entityKind = checkedIdentifier(line, "an entity kind");
        line.expect("role");
        @Nullable String roleName = null;
        @Nullable String fanOutPrimitiveId = null;
        @Nullable String rolesPrimitiveId = null;
        if (line.consumeIf(KEYWORD_EACH)) {
            rolesPrimitiveId = primitiveId(line);
        } else {
            roleName = roleName(line);
            if (line.consumeIf(KEYWORD_EACH)) {
                fanOutPrimitiveId = primitiveId(line);
            }
        }
        var askForm = parseAskForm(line);
        line.expectEnd();
        var consultRoles = new ArrayList<String>();
        while (nextStatementIs(KEYWORD_CONSULT)) {
            var consult = nextLine();
            consult.next("the keyword 'consult'");
            consult.expect("role");
            consultRoles.add(roleName(consult));
            consult.expectEnd();
        }
        return new StateBehavior.ModelJob(entityKind, roleName, fanOutPrimitiveId, rolesPrimitiveId, askForm,
                consultRoles, parseTransitions());
    }

    /**
     * Reads the asking axis of a task state: absent, {@code ask}, or {@code ask fresh}. Both forms offer the
     * {@code ask} link; {@code ask fresh} orders the server never to continue the task after its question (Workflow DSL
     * § Task States).
     *
     * @param line the cursor after the role clauses
     * @return the form the state declares
     */
    private static StateBehavior.AskForm parseAskForm(LineCursor line) {
        if (!line.consumeIf(KEYWORD_ASK)) {
            return StateBehavior.AskForm.NONE;
        }
        return line.consumeIf(KEYWORD_FRESH) ? StateBehavior.AskForm.ASK_FRESH : StateBehavior.AskForm.ASK;
    }

    private StateBehavior parseCall() {
        var line = nextLine();
        line.next("the keyword 'call'");
        var subWorkflowId = stateId(line);
        @Nullable String entry = null;
        if (line.consumeIf(KEYWORD_ENTRY)) {
            entry = identifier(line, "the name of the callee's entry").text();
        }
        var bindings = new LinkedHashMap<String, CallValue>();
        if (line.consumeIf(OPEN_PAREN) && !line.consumeIf(CLOSE_PAREN)) {
            do {
                var name = paramName(line);
                if (bindings.containsKey(name.text())) {
                    throw refuse(RefusalRule.DUPLICATE_ID, name, "the parameter '%s' is bound twice", name.text());
                }
                line.expect(EQUALS);
                bindings.put(name.text(), callValue(line));
            } while (line.consumeIf(COMMA));
            line.expect(CLOSE_PAREN);
        }
        line.expectEnd();
        return new StateBehavior.SubWorkflowCall(subWorkflowId, entry, bindings, parseTransitions());
    }

    private StateBehavior parseQuestion() {
        var line = nextLine();
        line.next("the keyword 'question'");
        var questionClass = line.next("a question class");
        if (questionClass.kind() != Token.Kind.IDENT || !QUESTION_CLASSES.contains(questionClass.text())) {
            throw refuse(RefusalRule.STRUCTURE, questionClass, EXPECTED_BUT_FOUND, "a question class",
                    questionClass.text());
        }
        line.expectEnd();
        var transitions = parseTransitions();
        return new StateBehavior.QuestionWait(questionClass.text(), transitions);
    }

    private List<LinkSpec> parseLinks(boolean required) {
        var links = new ArrayList<LinkSpec>();
        if (required || nextStatementIs(KEYWORD_LINK)) {
            do {
                links.add(parseLink());
            } while (nextStatementIs(KEYWORD_LINK));
        }
        return links;
    }

    private LinkSpec parseLink() {
        var line = statement(KEYWORD_LINK, "a link clause");
        var keyword = line.first();
        var relation = keyword(line, LinkRelation.class, "a link relation");
        var idPattern = new StringBuilder(identifier(line, "an action").text());
        if (line.consumeIf(COLON)) {
            idPattern.append(COLON);
            if (line.consumeIf("<")) {
                idPattern.append('<').append(identifier(line, "an entity placeholder").text()).append('>');
                line.expect(">");
            } else {
                idPattern.append(identifier(line, "the suffix of the link id").text());
            }
        }
        var form = relation.defaultForm();
        if (line.consumeIf(OPEN_BRACKET)) {
            form = keyword(line, LinkForm.class, "a link form");
            line.expect(CLOSE_BRACKET);
        }
        line.expect(OPEN_PAREN);
        var params = new ArrayList<ParamSpec>();
        var names = new HashSet<String>();
        if (!line.consumeIf(CLOSE_PAREN)) {
            do {
                var param = paramSpec(line);
                if (!names.add(param.name())) {
                    throw refuse(RefusalRule.DUPLICATE_ID, param.location().line(), param.location().column(),
                            PARAMETER_DECLARED_TWICE.formatted(param.name()));
                }
                params.add(param);
            } while (line.consumeIf(COMMA));
            line.expect(CLOSE_PAREN);
        }
        line.expectEnd();
        @Nullable GuardSpec guard = nextStatementIs(KEYWORD_GUARD) ? parseGuard() : null;
        var action = statement(KEYWORD_DO, "the 'do <primitive>' action of the link");
        var primitive = primitiveId(action);
        action.expectEnd();
        return new LinkSpec(relation, idPattern.toString(), form, params, guard,
                new LinkAction.ExecutePrimitive(primitive), parseTransitions(), location(keyword));
    }

    private ParamSpec paramSpec(LineCursor line) {
        var name = paramName(line);
        line.expect(COLON);
        var type = typeSpec(line);
        var optional = line.consumeIf("?");
        return new ParamSpec(name.text(), type, optional, location(name));
    }

    /** Reads the {@code guard} line of a link; the caller has seen that the next statement is one. */
    private GuardSpec parseGuard() {
        var line = nextLine();
        line.next("the keyword 'guard'");
        var expr = guardExpr(line, 0);
        line.expectEnd();
        var conditions = new ArrayList<ConfigCondition>();
        var keys = new HashSet<String>();
        if (nextStatementIs(KEYWORD_DEPENDS_ON_CONFIG)) {
            var config = nextLine();
            config.next("the keyword 'depends_on_config'");
            config.expect(OPEN_BRACKET);
            do {
                conditions.add(configCondition(config, keys));
            } while (config.consumeIf(COMMA));
            config.expect(CLOSE_BRACKET);
            config.expectEnd();
        }
        return new GuardSpec(expr, conditions);
    }

    /**
     * Reads one {@code key=value} entry of a {@code depends_on_config} clause. The parser owns the two refusals of the
     * form: a key that names no value, and a key the clause already names; whether the key exists and the value lies in
     * its domain is the verifier's (Rule 3).
     */
    private ConfigCondition configCondition(LineCursor line, Set<String> seen) {
        var first = line.next(CONFIGURATION_KEY);
        var key = configKey(first, line);
        if (!line.hasNext() || !line.peek().is(EQUALS)) {
            throw refuse(RefusalRule.STRUCTURE, first,
                    "the configuration key '%s' names no value; an entry of depends_on_config is key=value", key);
        }
        line.expect(EQUALS);
        var value = configValue(line);
        if (!seen.add(key)) {
            throw refuse(RefusalRule.STRUCTURE, first,
                    "the configuration key '%s' is named twice in one depends_on_config clause", key);
        }
        return new ConfigCondition(key, value);
    }

    /** Reads the value of a configuration key: an enum value, or several joined by dots. */
    private String configValue(LineCursor line) {
        var value = new StringBuilder(enumValue(line).text());
        while (line.consumeIf(DOT)) {
            value.append('.').append(enumValue(line).text());
        }
        return value.toString();
    }

    private GuardExpr guardExpr(LineCursor line, int depth) {
        var left = guardTerm(line, depth);
        while (line.consumeIf(KEYWORD_OR)) {
            left = new GuardExpr.Or(left, guardTerm(line, depth));
        }
        return left;
    }

    private GuardExpr guardTerm(LineCursor line, int depth) {
        var left = guardFactor(line, depth);
        while (line.consumeIf(KEYWORD_AND)) {
            left = new GuardExpr.And(left, guardFactor(line, depth));
        }
        return left;
    }

    private GuardExpr guardFactor(LineCursor line, int depth) {
        var negated = line.consumeIf(KEYWORD_NOT);
        GuardExpr expr;
        if (line.hasNext() && line.peek().is(OPEN_PAREN)) {
            var open = line.next("'('");
            if (depth >= MAX_GUARD_DEPTH) {
                throw refuse(RefusalRule.STRUCTURE, open, "the guard nests deeper than %d parentheses",
                        MAX_GUARD_DEPTH);
            }
            expr = guardExpr(line, depth + 1);
            line.expect(CLOSE_PAREN);
        } else {
            expr = guardAtom(line);
        }
        return negated ? new GuardExpr.Not(expr) : expr;
    }

    private GuardExpr guardAtom(LineCursor line) {
        var what = "a guard (in_worktree, has_open_findings, all_tasks_completed or predicate:<primitive>)";
        var atom = line.next(what);
        var kind = atom.kind() == Token.Kind.IDENT ? GuardKind.fromKeyword(atom.text()) : Optional.<GuardKind>empty();
        if (kind.isEmpty()) {
            throw refuse(RefusalRule.STRUCTURE, atom, EXPECTED_BUT_FOUND, what, atom.text());
        }
        return switch (kind.get()) {
            case IN_WORKTREE -> new GuardExpr.InWorktree();
            case HAS_OPEN_FINDINGS -> new GuardExpr.HasOpenFindings();
            case ALL_TASKS_COMPLETED -> new GuardExpr.AllTasksCompleted();
            case PREDICATE -> {
                line.expect(COLON);
                yield new GuardExpr.CustomPredicate(primitiveId(line));
            }
        };
    }

    /**
     * @return the grammar keywords and clauses the parser admits, the table the process designer's catalogue reads
     */
    public static List<GrammarClause> clauses() {
        return List.of(GrammarClause.values());
    }

    private List<OutcomeTransition> parseTransitions() {
        if (!nextIsTransition()) {
            throw refuseExpected("an outcome transition '<outcome> -> <state>'");
        }
        var transitions = new ArrayList<OutcomeTransition>();
        while (nextIsTransition()) {
            transitions.add(parseTransition());
        }
        return transitions;
    }

    private OutcomeTransition parseTransition() {
        var line = nextLine();
        var outcomeToken = line.peek();
        var outcome = outcomeName(line);
        line.expect(ARROW);
        var target = stateId(line);
        line.expectEnd();
        @Nullable ResultGuard resultGuard = null;
        if (nextStatementIs(KEYWORD_GUARD)) {
            var guard = nextLine();
            guard.next("the keyword 'guard'");
            var negated = guard.consumeIf(KEYWORD_NOT);
            guard.expect(KEYWORD_RESULT);
            guard.expect(DOT);
            var field = paramName(guard);
            guard.expectEnd();
            resultGuard = new ResultGuard(field.text(), negated);
        }
        var completions = new ArrayList<StepCompletion>();
        while (nextStatementIs("completes")) {
            completions.add(parseCompletion());
        }
        return new OutcomeTransition(outcome, target, resultGuard, completions, location(outcomeToken));
    }

    private StepCompletion parseCompletion() {
        var line = nextLine();
        var keyword = line.next("the keyword 'completes'");
        var stepId = segment(line, "a step segment") + COLON;
        line.expect(COLON);
        stepId += segment(line, "a step segment");
        line.expect("as");
        var completion = keyword(line, StepCompletionStatus.class, "a step completion");
        line.expectEnd();
        return new StepCompletion(stepId, completion, location(keyword));
    }

    private ParamType typeSpec(LineCursor line) {
        if (line.consumeIf(KEYWORD_LIST)) {
            line.expect("<");
            if (line.hasNext() && line.peek().is(KEYWORD_SECRET)) {
                throw refuse(RefusalRule.STRUCTURE, line.peek(),
                        "a secret is never the element of a list: 'list<secret>' is no type");
            }
            var element = scalarType(line);
            line.expect(">");
            return new ParamType.ListOf(element);
        }
        return scalarType(line);
    }

    private ParamType scalarType(LineCursor line) {
        var type = line.next("a type (text, secret, int, enum or schema)");
        return switch (type.kind() == Token.Kind.IDENT ? type.text() : "") {
            case "text" -> {
                if (!line.hasNext() || !line.peek().is(OPEN_BRACKET)) {
                    yield new ParamType.Text(null, null);
                }
                var range = intRange(line);
                yield new ParamType.Text(range.low(), range.high());
            }
            case KEYWORD_SECRET -> {
                if (!line.hasNext() || !line.peek().is(OPEN_BRACKET)) {
                    yield new ParamType.Secret(null, null);
                }
                var range = intRange(line);
                yield new ParamType.Secret(range.low(), range.high());
            }
            case "int" -> intType(line);
            case "enum" -> enumValues(line);
            case KEYWORD_SCHEMA -> new ParamType.SchemaRef(schemaName(line));
            default -> throw refuse(RefusalRule.STRUCTURE, type, EXPECTED_BUT_FOUND,
                    "a type (text, secret, int, enum, schema or list)", type.text());
        };
    }

    /** Reads an {@code int_range} {@code [<low>..<high>]}; the caller has seen that the next token opens it. */
    private Range intRange(LineCursor line) {
        line.expect(OPEN_BRACKET);
        var low = intValue(line, true);
        line.expect("..");
        var high = intValue(line, false);
        line.expect(CLOSE_BRACKET);
        return new Range(low, high);
    }

    private ParamType.Int intType(LineCursor line) {
        if (!line.hasNext() || !line.peek().is(OPEN_BRACKET)) {
            return new ParamType.Int(null, null);
        }
        var range = intRange(line);
        return new ParamType.Int(range.low(), range.high());
    }

    private ParamType.EnumOf enumValues(LineCursor line) {
        line.expect(OPEN_BRACKET);
        var values = new ArrayList<String>();
        do {
            addDistinct(values, enumValue(line), "set");
        } while (line.consumeIf("|"));
        line.expect(CLOSE_BRACKET);
        return new ParamType.EnumOf(values);
    }

    /** Adds an enum value to a list or set of values, refusing a value the list already holds. */
    private void addDistinct(List<String> values, Token value, String container) {
        if (values.contains(value.text())) {
            throw refuse(RefusalRule.DUPLICATE_ID, value, "the value '%s' occurs twice in the %s", value.text(),
                    container);
        }
        values.add(value.text());
    }

    private String schemaName(LineCursor line) {
        line.expect(OPEN_BRACKET);
        var name = segment(line, "a schema name");
        line.expect(CLOSE_BRACKET);
        return name;
    }

    private CallValue callValue(LineCursor line) {
        if (line.hasNext() && line.peek().is("slot") && line.peekIs(1, DOT)) {
            line.next("the keyword 'slot'");
            line.expect(DOT);
            var name = paramName(line);
            return new CallValue.SlotRef(name.text());
        }
        if (line.consumeIf(OPEN_BRACKET)) {
            var values = new ArrayList<String>();
            if (line.consumeIf(CLOSE_BRACKET)) {
                return new CallValue.EnumList(values);
            }
            do {
                addDistinct(values, enumValue(line), "list");
            } while (line.consumeIf(COMMA));
            line.expect(CLOSE_BRACKET);
            return new CallValue.EnumList(values);
        }
        if (line.hasNext() && line.peek().kind() == Token.Kind.INT) {
            return new CallValue.IntValue(intValue(line, true));
        }
        return new CallValue.EnumValue(enumValue(line).text());
    }

    private Token enumValue(LineCursor line) {
        var value = line.next("an enum value");
        if (value.kind() != Token.Kind.IDENT && value.kind() != Token.Kind.ENUM_VALUE) {
            throw refuse(RefusalRule.STRUCTURE, value, EXPECTED_BUT_FOUND, "an enum value", value.text());
        }
        return value;
    }

    private int positiveInt(LineCursor line) {
        return intValue(line, false);
    }

    private int intValue(LineCursor line, boolean zeroAllowed) {
        var what = zeroAllowed ? "an integer" : "a positive integer";
        var value = line.next(what);
        var valid = value.kind() == Token.Kind.INT
                && (POSITIVE_INT.matcher(value.text()).matches() || zeroAllowed && "0".equals(value.text()));
        if (!valid) {
            throw refuse(RefusalRule.STRUCTURE, value, EXPECTED_BUT_FOUND, what, value.text());
        }
        try {
            return Integer.parseInt(value.text());
        } catch (NumberFormatException _) {
            throw refuse(RefusalRule.STRUCTURE, value, "the integer '%s' is out of range", value.text());
        }
    }

    private String stateId(LineCursor line) {
        var id = new StringBuilder(checkedIdentifier(line, "a state identifier"));
        while (line.consumeIf(DOT)) {
            id.append('.').append(checkedIdentifier(line, "a segment of a state identifier"));
        }
        return id.toString();
    }

    private String primitiveId(LineCursor line) {
        var domain = checkedIdentifier(line, "a primitive identifier '<domain>.<name>'");
        line.expect(DOT);
        return domain + DOT + checkedIdentifier(line, "the name of a primitive");
    }

    private String configKey(Token start, LineCursor line) {
        var first = requireIdentifier(start, CONFIGURATION_KEY);
        if (!CONFIG_KEY_STEMS.contains(first.text())) {
            rejectReserved(first, CONFIGURATION_KEY);
        }
        var key = new StringBuilder(first.text());
        while (line.consumeIf(DOT)) {
            key.append('.').append(checkedIdentifier(line, "a segment of a configuration key"));
        }
        return key.toString();
    }

    private String outcomeName(LineCursor line) {
        return checkedIdentifier(line, "an outcome name");
    }

    private String roleName(LineCursor line) {
        return checkedIdentifier(line, "a role name");
    }

    /**
     * Reads a keyword that names a constant of an enumeration: the lower-case name of the constant, the form the
     * printer writes. The admitted keywords are read off the constants, so a new constant is admitted with no change
     * here.
     */
    private <E extends Enum<E>> E keyword(LineCursor line, Class<E> type, String what) {
        var constants = type.getEnumConstants();
        var keywords = Arrays.stream(constants).map(WorkflowParser::keywordOf).toList();
        var expected = "%s (%s)".formatted(what, listing(keywords));
        var value = line.next(expected);
        var position = value.kind() == Token.Kind.IDENT ? keywords.indexOf(value.text()) : -1;
        if (position < 0) {
            throw refuse(RefusalRule.STRUCTURE, value, EXPECTED_BUT_FOUND, expected, value.text());
        }
        return constants[position];
    }

    private static String keywordOf(Enum<?> constant) {
        return constant.name().toLowerCase(Locale.ROOT);
    }

    /** Lists the words as prose: {@code a, b or c}. */
    private static String listing(List<String> words) {
        if (words.size() == 1) {
            return words.getFirst();
        }
        return String.join(", ", words.subList(0, words.size() - 1)) + " or " + words.getLast();
    }

    private Token paramName(LineCursor line) {
        var name = line.next(EXPECTATION_PARAMETER_NAME);
        rejectReserved(name, EXPECTATION_PARAMETER_NAME);
        if (name.kind() != Token.Kind.IDENT || !PARAM_NAME.matcher(name.text()).matches()) {
            throw refuse(RefusalRule.STRUCTURE, name, EXPECTED_BUT_FOUND, EXPECTATION_PARAMETER_NAME, name.text());
        }
        return name;
    }

    private String segment(LineCursor line, String what) {
        var value = line.next(what);
        if (value.kind() != Token.Kind.IDENT || !SEGMENT.matcher(value.text()).matches()) {
            throw refuse(RefusalRule.STRUCTURE, value, EXPECTED_BUT_FOUND, what, value.text());
        }
        return value.text();
    }

    /** An identifier that may not be a reserved keyword. */
    private String checkedIdentifier(LineCursor line, String what) {
        var value = line.next(what);
        rejectReserved(value, what);
        return requireIdentifier(value, what).text();
    }

    private Token identifier(LineCursor line, String what) {
        return requireIdentifier(line.next(what), what);
    }

    private Token requireIdentifier(Token value, String what) {
        if (value.kind() != Token.Kind.IDENT) {
            throw refuse(RefusalRule.STRUCTURE, value, EXPECTED_BUT_FOUND, what, value.text());
        }
        return value;
    }

    private void rejectReserved(Token value, String what) {
        if (value.kind() == Token.Kind.IDENT && RESERVED_KEYWORDS.contains(value.text())) {
            throw refuse(RefusalRule.RESERVED_KEYWORD, value, "'%s' is a reserved keyword and cannot be %s",
                    value.text(), what);
        }
    }

    private boolean hasLine() {
        return index < lines.size();
    }

    private Token firstOfNextLine() {
        return lines.get(index).tokens().getFirst();
    }

    private boolean nextStatementIs(String keyword) {
        return hasLine() && firstOfNextLine().kind() == Token.Kind.IDENT && firstOfNextLine().is(keyword);
    }

    private boolean nextIsTransition() {
        if (!hasLine()) {
            return false;
        }
        var tokens = lines.get(index).tokens();
        return tokens.size() >= 2 && tokens.get(1).is(ARROW);
    }

    private LineCursor nextLine() {
        return new LineCursor(lines.get(index++));
    }

    /** Takes the next line, which must open with the keyword, and returns it with the keyword consumed. */
    private LineCursor statement(String keyword, String what) {
        if (!nextStatementIs(keyword)) {
            throw refuseExpected(what);
        }
        var line = nextLine();
        line.next(what);
        return line;
    }

    /** The refusal of the next line, or of the end of the unit, where the grammar expects the given construct. */
    private Refusal refuseExpected(String what) {
        if (!hasLine()) {
            return refuseAtEnd(RefusalRule.STRUCTURE, EXPECTED_BUT_UNIT_ENDS.formatted(what));
        }
        return refuse(RefusalRule.STRUCTURE, firstOfNextLine(), EXPECTED_BUT_FOUND, what, firstOfNextLine().text());
    }

    private SourceLocation location(Token token) {
        return new SourceLocation(resourceName, token.line(), token.column());
    }

    private Refusal refuse(RefusalRule rule, Token at, String format, Object... arguments) {
        return refuse(rule, at.line(), at.column(), format.formatted(arguments));
    }

    private Refusal refuse(RefusalRule rule, int line, int column, String message) {
        return new Refusal(rule, line, column, message);
    }

    /**
     * The refusal of the end of the unit: just after the last token of the body, or at the first line of the body when
     * the body holds no token.
     */
    private Refusal refuseAtEnd(RefusalRule rule, String message) {
        if (lines.isEmpty()) {
            return refuse(rule, bodyLine, 1, message);
        }
        var last = lines.getLast();
        return refuse(rule, last.number(), last.tokens().getLast().endColumn(), message);
    }

    /** The bounds of an {@code int_range}, {@code [<low>..<high>]}. */
    private record Range(int low, int high) {
    }

    /** The tokens of one line, read from left to right. */
    private final class LineCursor {

        private final WorkflowLexer.Line line;
        private int position;

        private LineCursor(WorkflowLexer.Line line) {
            this.line = line;
        }

        Token first() {
            return line.tokens().getFirst();
        }

        boolean hasNext() {
            return position < line.tokens().size();
        }

        Token peek() {
            return line.tokens().get(position);
        }

        boolean peekIs(int offset, String text) {
            var at = position + offset;
            return at < line.tokens().size() && line.tokens().get(at).is(text);
        }

        boolean consumeIf(String text) {
            if (hasNext() && peek().is(text)) {
                position++;
                return true;
            }
            return false;
        }

        Token next(String what) {
            if (!hasNext()) {
                throw refuse(RefusalRule.STRUCTURE, line.number(), line.tokens().getLast().endColumn(),
                        "expected %s but the line ends".formatted(what));
            }
            return line.tokens().get(position++);
        }

        void expect(String text) {
            var token = next("'" + text + "'");
            if (!token.is(text)) {
                throw refuse(RefusalRule.STRUCTURE, token, EXPECTED_BUT_FOUND, "'" + text + "'", token.text());
            }
        }

        void expectEnd() {
            if (hasNext()) {
                throw refuse(RefusalRule.STRUCTURE, peek(), "unexpected '%s' at the end of the line", peek().text());
            }
        }
    }

    /**
     * The first refusal, carried out of the recursive descent and turned into a {@link Diagnostic} by
     * {@link #parse}; it never leaves the parser.
     */
    private static final class Refusal extends RuntimeException {

        @Serial
        private static final long serialVersionUID = 1L;

        private final RefusalRule rule;
        private final int line;
        private final int column;

        private Refusal(RefusalRule rule, int line, int column, String message) {
            super(message, null, false, false);
            this.rule = rule;
            this.line = line;
            this.column = column;
        }
    }
}
