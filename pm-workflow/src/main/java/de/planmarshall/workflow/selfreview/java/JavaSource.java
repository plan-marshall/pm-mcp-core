/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview.java;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.finalize.JavaTokens;
import de.planmarshall.workflow.finalize.JavaTokens.Kind;
import de.planmarshall.workflow.finalize.JavaTokens.Token;
import de.planmarshall.workflow.finalize.LineRange;

/**
 * The types and members of one Java text, found in its tokens by their brackets. It is no parser: it finds where a
 * declaration starts and ends, its names, its modifiers and its parameters, and leaves everything inside a body to the
 * detectors. A text it cannot follow gives the declarations up to there.
 *
 * @param code    the tokens of the code
 * @param types   the types, outer before inner
 * @param members the methods, constructors, fields and initializers of all types
 * @since 0.1
 */
record JavaSource(List<Token> code, List<Type> types, List<Member> members) {

    private static final String PUBLIC = "public";
    /** The modifier of what belongs to the class. */
    static final String STATIC = "static";
    private static final String FINAL = "final";
    private static final String INTERFACE = "interface";

    private static final Set<String> MODIFIERS = Set.of(PUBLIC, "protected", "private", STATIC, FINAL,
            "abstract", "synchronized", "native", "strictfp", "transient", "volatile", "default", "sealed", "non");

    /** A backslash with what it escapes: the code of a character or another one. */
    private static final Pattern ESCAPE = Pattern.compile("\\\\(?:u+([0-9a-fA-F]{4})|.)", Pattern.DOTALL);

    /** What a declaration of a type begins with, in front of its name. */
    static final Set<String> TYPE_KEYWORDS = Set.of("class", INTERFACE, "enum", "record");

    /** What a member is. */
    enum MemberKind {
        /** A method. */
        METHOD,
        /** A constructor, the compact one of a record included. */
        CONSTRUCTOR,
        /** A field with its initializer. */
        FIELD,
        /** An initializer block. */
        INITIALIZER
    }

    /**
     * A type.
     *
     * @param name        its name with those of its outer types
     * @param keyword     how it is declared
     * @param modifiers   its modifiers
     * @param annotations the simple names of its annotations
     * @param constants   the constants of an enum, each with its first string argument or its own name
     * @param builtAt     the positions of the brackets that open the arguments of the constants
     * @param head        its declaration up to its body, as compared between two versions
     * @param lines       its lines
     */
    @Builder
    record Type(String name, String keyword, Set<String> modifiers, Set<String> annotations, List<Constant> constants,
    List<Integer> builtAt, String head, LineRange lines) {

        /** @return the name without its outer types */
        String simpleName() {
            return name.substring(name.lastIndexOf('.') + 1);
        }

        /** @return the simple names of the types it extends or implements, without their arguments */
        Set<String> supertypes() {
            var names = new HashSet<String>();
            var listed = false;
            var tokens = JavaTokens.of(head).code();
            var index = 0;
            while (index < tokens.size()) {
                var token = tokens.get(index);
                if (token.is("<")) {
                    index = behindTypeParameters(tokens, index);
                } else if (token.is("(")) {
                    index = closing(tokens, index) + 1;
                } else if (token.is("@")) {
                    index = nameOfAnnotation(tokens, index) + 1;
                } else {
                    var isKeyword = Set.of("extends", "implements", "permits").contains(token.text());
                    listed = isKeyword ? !token.is("permits") : listed;
                    if (listed && !isKeyword && token.kind() == Kind.IDENTIFIER && !isAt(tokens, index + 1, ".")) {
                        names.add(token.text());
                    }
                    index++;
                }
            }
            return names;
        }
    }

    /**
     * A constant of an enum.
     *
     * @param name      its name
     * @param wireName  the first string it is built from; its name when there is none
     * @param arguments everything it is built from; empty without arguments
     */
    record Constant(String name, String wireName, String arguments) {
    }

    /**
     * A parameter.
     *
     * @param type       its type as written, without annotations
     * @param name       its name
     * @param annotation whether an annotation demands a value of it ({@code @NonNull}, {@code @NotNull})
     */
    record Parameter(String type, String name, boolean annotation) {
    }

    /**
     * A member.
     *
     * @param type        the name of its type
     * @param name        its name
     * @param kind        what it is
     * @param parameters  its parameters; for a compact constructor the components of the record
     * @param modifiers   its modifiers; a member of an interface is {@code public}
     * @param annotations the simple names of its annotations
     * @param declared    for a field its annotations, modifiers and type, which it can share with others; else empty
     * @param from        the position of its first token; for a further field of one declaration that of its name
     * @param bodyFrom    the position behind the bracket that opens its body, or of the first token of an initial value
     * @param to          the position behind its last token
     * @param javadoc     its Javadoc comment; {@code null} without one
     */
    @Builder
    record Member(String type, String name, MemberKind kind, List<Parameter> parameters, Set<String> modifiers,
    Set<String> annotations, String declared, int from, int bodyFrom, int to, @Nullable String javadoc) {

        /** @return whether it is a method or a constructor */
        boolean isExecutable() {
            return kind == MemberKind.METHOD || kind == MemberKind.CONSTRUCTOR;
        }

        /** @return whether it has a body or an initial value */
        boolean hasBody() {
            return bodyFrom < to;
        }

        /** @return the type and the name, as a reason names the member */
        String key() {
            return type + "#" + name;
        }

        /** @return the key with the types of its parameters */
        String signature() {
            return key() + parameters.stream().map(Parameter::type).toList();
        }

        /** @return what tells it from every other member of its file: a field can have the name of a method */
        String identity() {
            return kind + " " + signature();
        }

        /** @return whether its last parameter takes any number of arguments */
        boolean isVariable() {
            return !parameters.isEmpty() && parameters.getLast().type().endsWith("...");
        }
    }

    /**
     * @param text a Java text
     * @return its types and members
     */
    static JavaSource of(String text) {
        var tokens = JavaTokens.of(text);
        var reader = new Reader(tokens);
        reader.readTypes("", tokens.code().size(), null);
        return new JavaSource(tokens.code(), List.copyOf(reader.types), List.copyOf(reader.members));
    }

    /**
     * @param member a member of this text
     * @return the tokens of its body or of its initial value
     */
    List<Token> body(Member member) {
        return code.subList(member.bodyFrom(), Math.max(member.bodyFrom(), member.to()));
    }

    /**
     * @param member a member of this text
     * @return its lines without its Javadoc
     */
    LineRange lines(Member member) {
        return new LineRange(code.get(member.from()).line(),
                code.get(Math.max(member.from(), member.to() - 1)).lastLine());
    }

    /**
     * @param tokens   some tokens
     * @param position the position of an opening bracket
     * @return the position of the bracket that closes it, or the last position when none does
     */
    static int closing(List<Token> tokens, int position) {
        var depth = 0;
        for (var index = position; index < tokens.size(); index++) {
            if (tokens.get(index).kind() == Kind.SYMBOL) {
                depth += step(tokens.get(index).text());
                if (depth == 0) {
                    return index;
                }
            }
        }
        return tokens.size() - 1;
    }

    /**
     * @param tokens   some tokens
     * @param position the position of a closing bracket
     * @return the position of the bracket that opens it, or the first position when none does
     */
    static int opening(List<Token> tokens, int position) {
        var depth = 0;
        for (var index = position; index > 0; index--) {
            if (tokens.get(index).kind() == Kind.SYMBOL) {
                depth += step(tokens.get(index).text());
                if (depth == 0) {
                    return index;
                }
            }
        }
        return 0;
    }

    /**
     * @param tokens some tokens
     * @param open   the position of an opening bracket
     * @return the tokens between it and the bracket that closes it
     */
    static List<Token> inner(List<Token> tokens, int open) {
        var close = closing(tokens, open);
        return tokens.subList(Math.min(open + 1, close), close);
    }

    /**
     * @param body  the tokens of a body
     * @param index a position in it
     * @return whether the token there stands in no bracket of the body
     */
    static boolean isOutermost(List<Token> body, int index) {
        return body.subList(0, index).stream().filter(token -> token.kind() == Kind.SYMBOL)
                .mapToInt(token -> step(token.text())).sum() == 0;
    }

    private static int step(String symbol) {
        return switch (symbol) {
            case "(", "[", "{" -> 1;
            case ")", "]", "}" -> -1;
            default -> 0;
        };
    }

    /**
     * Splits tokens at a separator that stands outside every bracket and between no type arguments.
     *
     * @param tokens    some tokens
     * @param separator the symbols of the separator
     * @return the parts, without the empty ones
     */
    static List<List<Token>> split(List<Token> tokens, String separator) {
        var parts = new ArrayList<List<Token>>();
        var start = 0;
        var depth = 0;
        var index = 0;
        while (index < tokens.size()) {
            var token = tokens.get(index);
            if (depth == 0 && matches(tokens, index, separator)) {
                parts.add(tokens.subList(start, index));
                index += separator.length();
                start = index;
                continue;
            }
            depth += token.kind() == Kind.SYMBOL ? step(token.text()) : 0;
            index = depth == 0 ? behindTypeArguments(tokens, index) : index + 1;
        }
        parts.add(tokens.subList(start, tokens.size()));
        return parts.stream().filter(part -> !part.isEmpty()).toList();
    }

    /**
     * The position behind a token, or behind the type arguments that open with it. A comparison opens none: type
     * arguments hold nothing but names and stand behind a dot or the name of a type. A name in capitals can be a
     * constant; it is a type behind {@code new} or {@code instanceof} and in front of {@code ::}.
     */
    private static int behindTypeArguments(List<Token> tokens, int index) {
        if (index == 0 || !tokens.get(index).is("<")) {
            return index + 1;
        }
        var end = endOfTypeArguments(tokens, index);
        var isReference = end + 1 < tokens.size() && tokens.get(end).is(":") && tokens.get(end + 1).is(":");
        return isReference || tokens.get(index - 1).is(".") || GuardStrength.isTypeName(tokens.get(index - 1).text())
                || isMadeOrTested(tokens, index - 1) ? end : index + 1;
    }

    /** Whether a name, with the names it is qualified by, stands behind {@code new} or {@code instanceof}. */
    private static boolean isMadeOrTested(List<Token> tokens, int name) {
        var index = name;
        while (index > 1 && tokens.get(index - 1).is(".")) {
            index -= 2;
        }
        return index > 0 && (tokens.get(index - 1).is("new") || tokens.get(index - 1).is("instanceof"));
    }

    /** The position behind the bracket that closes type arguments, or behind the opening one when they are none. */
    private static int endOfTypeArguments(List<Token> tokens, int index) {
        var depth = 0;
        var position = index;
        while (position < tokens.size() && (isInTypeArguments(tokens.get(position))
                || tokens.get(position).is("(") && isOfAnnotation(tokens, position))) {
            if (tokens.get(position).is("<")) {
                depth++;
            } else if (tokens.get(position).is(">")) {
                depth--;
            }
            if (depth == 0) {
                return position + 1;
            }
            position = tokens.get(position).is("(") ? closing(tokens, position) + 1 : position + 1;
        }
        return index + 1;
    }

    /** The position of the simple name of an annotation that starts at a position. */
    static int nameOfAnnotation(List<Token> tokens, int at) {
        var name = at + 1;
        // the dots of a variable number of arguments can stand behind it
        while (isAt(tokens, name + 1, ".") && name + 2 < tokens.size()
                && tokens.get(name + 2).kind() == Kind.IDENTIFIER) {
            name += 2;
        }
        return name;
    }

    private static boolean isAt(List<Token> tokens, int position, String symbol) {
        return position < tokens.size() && tokens.get(position).is(symbol);
    }

    /** The position behind the type parameters or arguments that start at a position; the position itself without. */
    private static int behindTypeParameters(List<Token> tokens, int position) {
        var depth = 0;
        var next = position;
        while (next < tokens.size() && (depth > 0 || tokens.get(next).is("<"))) {
            if (tokens.get(next).is("<")) {
                depth++;
            } else if (tokens.get(next).is(">")) {
                depth--;
            }
            // the arguments of an annotation can hold a comparison
            next = tokens.get(next).is("(") ? closing(tokens, next) + 1 : next + 1;
        }
        return next;
    }

    /**
     * @param tokens some tokens
     * @param open   the position of an opening bracket
     * @return whether it opens the arguments of an annotation
     */
    static boolean isOfAnnotation(List<Token> tokens, int open) {
        var name = open - 1;
        while (name > 1 && tokens.get(name - 1).is(".")) {
            name -= 2;
        }
        return name > 0 && tokens.get(name - 1).is("@");
    }

    /**
     * @param tokens some tokens
     * @param close  the position of the bracket that closes type arguments
     * @return the position of the one that opens them; 0 without one
     */
    static int openingOfTypeArguments(List<Token> tokens, int close) {
        var depth = 0;
        var index = close;
        while (index > 0) {
            if (tokens.get(index).is(">")) {
                depth++;
            } else if (tokens.get(index).is("<")) {
                depth--;
            }
            if (depth == 0) {
                return index;
            }
            // the arguments of an annotation can hold a comparison
            index = tokens.get(index).is(")") ? opening(tokens, index) - 1 : index - 1;
        }
        return 0;
    }

    /**
     * @param tokens some tokens
     * @param call   the position of the name of a call
     * @return where the call starts behind the dot: at its type arguments, or at its name when it has none
     */
    static int behindReceiver(List<Token> tokens, int call) {
        if (call < 3 || !tokens.get(call - 1).is(">")) {
            return call;
        }
        var open = openingOfTypeArguments(tokens, call - 1);
        return open > 1 && tokens.get(open - 1).is(".") ? open : call;
    }

    /**
     * @param token a token
     * @return whether it can be a part of a type with its arguments
     */
    static boolean isInTypeArguments(Token token) {
        return token.kind() == Kind.IDENTIFIER
                || token.kind() == Kind.SYMBOL && "<>,.?&[]@".contains(token.text());
    }

    private static boolean matches(List<Token> tokens, int index, String separator) {
        if (index + separator.length() > tokens.size()) {
            return false;
        }
        for (var offset = 0; offset < separator.length(); offset++) {
            if (!tokens.get(index + offset).is(separator.substring(offset, offset + 1))) {
                return false;
            }
        }
        return true;
    }

    /**
     * @param tokens some tokens
     * @param call   the position of the name of a call
     * @return where what the call is made on starts, with the calls in front of it; the position itself without one
     */
    static int receiverStart(List<Token> tokens, int call) {
        var start = behindReceiver(tokens, call);
        while (start > 1 && tokens.get(start - 1).is(".")) {
            start -= 2;
            while (start > 0 && isClosing(tokens.get(start))) {
                var open = opening(tokens, start);
                if (open == 0 || tokens.get(open - 1).kind() == Kind.SYMBOL && !isClosing(tokens.get(open - 1))) {
                    return open;
                }
                start = open - 1;
            }
            start = behindReceiver(tokens, start);
        }
        return start;
    }

    private static boolean isClosing(Token token) {
        return token.is(")") || token.is("]");
    }

    /** One pass over the tokens. */
    private static final class Reader {

        private final List<Token> code;
        private final Map<Integer, String> javadocs = new HashMap<>();
        private final List<Type> types = new ArrayList<>();
        private final List<Member> members = new ArrayList<>();
        private int index;

        private Reader(JavaTokens tokens) {
            this.code = tokens.code();
            for (var each = 0; each < tokens.comments().size(); each++) {
                var comment = tokens.comments().get(each).text();
                if (comment.startsWith("/**")) {
                    javadocs.put(tokens.places().get(each), comment);
                }
            }
        }

        /** Reads the declarations up to a position, of the text itself or of the body of a type. */
        private void readTypes(String outer, int end, @Nullable Header owner) {
            while (index < end) {
                if (code.get(index).is(";") || code.get(index).is("}")) {
                    index++;
                } else {
                    readDeclaration(outer, end, owner);
                }
            }
        }

        private void readDeclaration(String outer, int end, @Nullable Header owner) {
            var header = readHeader();
            var keyword = typeKeyword();
            if (keyword.isPresent()) {
                if (owner != null && owner.isInterface()) {
                    header.modifiers.addAll(Set.of(PUBLIC, STATIC));
                }
                readType(outer, end, header, keyword.get());
            } else if (owner == null) {
                skipStatement(end);
            } else {
                readMember(outer, end, header, owner);
            }
        }

        /** Reads the annotations and modifiers in front of a declaration. */
        private Header readHeader() {
            var header = new Header(index, javadocs.get(index));
            while (index < code.size()) {
                var token = code.get(index);
                if (token.is("@") && index + 1 < code.size() && !code.get(index + 1).is(INTERFACE)) {
                    header.annotations.add(readAnnotation());
                } else if (MODIFIERS.contains(token.text()) && !isName(index)) {
                    header.modifiers.add(token.text());
                    index++;
                } else if (token.is("-")) {
                    index++;
                } else {
                    break;
                }
            }
            return header;
        }

        /** Whether a contextual keyword is used as a name here: a call, a type or a variable follows no modifier. */
        private boolean isName(int position) {
            if (position + 1 >= code.size()) {
                return false;
            }
            var next = code.get(position + 1);
            // the one modifier with a hyphen; without it, the word names a type
            return Set.of("(", "=", ";", ".", ",").contains(next.text())
                    || code.get(position).is("non") && !next.is("-");
        }

        private String readAnnotation() {
            index = nameOfAnnotation(code, index);
            var name = code.get(index).text();
            index++;
            if (index < code.size() && code.get(index).is("(")) {
                index = closing(code, index) + 1;
            }
            return name;
        }

        private Optional<String> typeKeyword() {
            if (index + 1 >= code.size()) {
                return Optional.empty();
            }
            var token = code.get(index);
            if (token.is("@") && code.get(index + 1).is(INTERFACE)) {
                if (index + 2 >= code.size()) {
                    return Optional.empty();
                }
                index++;
                return Optional.of("@interface");
            }
            var next = code.get(index + 1);
            var declares = TYPE_KEYWORDS.contains(token.text()) && next.kind() == Kind.IDENTIFIER
                    && (!token.is("record") || index + 2 < code.size()
                    && (code.get(index + 2).is("(") || code.get(index + 2).is("<")));
            return declares ? Optional.of(token.text()) : Optional.empty();
        }

        private void readType(String outer, int end, Header header, String keyword) {
            index++;
            var name = (outer.isEmpty() ? "" : outer + ".") + code.get(index).text();
            var open = index;
            while (open < end && !code.get(open).is("{")) {
                if (code.get(open).is("(")) {
                    if (!isOfAnnotation(code, open)) {
                        header.components = parameters(inner(code, open));
                    }
                    open = closing(code, open);
                }
                open++;
            }
            if (open >= end) {
                index = end;
                return;
            }
            var close = closing(code, open);
            index = open + 1;
            header.keyword = keyword;
            var builtAt = new ArrayList<Integer>();
            var constants = "enum".equals(keyword) ? readConstants(name, close, builtAt) : List.<Constant>of();
            types.add(new Type(name, keyword, Set.copyOf(header.modifiers), Set.copyOf(header.annotations), constants,
                    List.copyOf(builtAt), GuardConstructs.text(code.subList(header.from, open)),
                    new LineRange(code.get(header.from).line(), code.get(close).lastLine())));
            readTypes(name, close, header);
            index = close + 1;
        }

        private List<Constant> readConstants(String type, int close, List<Integer> builtAt) {
            var constants = new ArrayList<Constant>();
            while (index < close && !code.get(index).is(";")) {
                if (code.get(index).is(",")) {
                    index++;
                } else if (code.get(index).is("@")) {
                    readAnnotation();
                } else {
                    constants.add(readConstant(type, close, builtAt));
                }
            }
            return List.copyOf(constants);
        }

        private Constant readConstant(String type, int end, List<Integer> builtAt) {
            var name = code.get(index).text();
            var wireName = name;
            var arguments = "";
            index++;
            if (index < code.size() && code.get(index).is("(")) {
                builtAt.add(index);
                var close = closing(code, index);
                wireName = code.subList(index, close).stream()
                        .filter(token -> token.kind() == Kind.TEXT && token.text().startsWith("\""))
                        .map(token -> value(token.text())).findFirst().orElse(name);
                arguments = GuardConstructs.text(code.subList(index, close + 1));
                index = close + 1;
            }
            if (index < end && code.get(index).is("{")) {
                // the body of a constant declares members like a type of its own
                var close = Math.min(closing(code, index), end);
                index++;
                readTypes(type + "." + name, close, new Header(index, null));
                index = close + 1;
            }
            return new Constant(name, wireName, arguments);
        }

        private void skipStatement(int end) {
            while (index < end && !code.get(index).is(";")) {
                index = code.get(index).is("{") ? closing(code, index) + 1 : index + 1;
            }
            index++;
        }

        private void readMember(String type, int end, Header header, Header owner) {
            if (owner.isInterface() && !header.modifiers.contains("private")) {
                header.modifiers.add(PUBLIC);
            }
            var position = endOfDeclaration(end);
            var parenthesis = openingOfParameters(position);
            if (isField(position, end, parenthesis >= 0)) {
                readFields(type, end, header, owner);
                return;
            }
            var bodyless = position >= end || code.get(position).is(";");
            var close = bodyless ? Math.min(position, end - 1) : closing(code, position);
            var body = new Extent(bodyless ? close + 1 : position + 1, close + 1);
            if (parenthesis > 0) {
                readExecutable(type, header, parenthesis, body);
            } else if (position > index) {
                // the compact constructor of a record
                header.parameters = owner.components;
                add(header, type, code.get(position - 1).text(), MemberKind.CONSTRUCTOR, body);
            } else {
                // the blocks of one kind run together, one kind with the class and the other with each object
                add(header, type, header.modifiers.contains(STATIC) ? "static {}" : "{}", MemberKind.INITIALIZER,
                        body);
            }
            index = close + 1;
        }

        private boolean isField(int position, int end, boolean hasParenthesis) {
            var isEnd = position >= end || code.get(position).is(";");
            return isEnd ? !hasParenthesis && position > index : code.get(position).is("=");
        }

        /** The position of what ends a declaration that starts here: the body, the initial value or the semicolon. */
        private int endOfDeclaration(int end) {
            var position = index;
            while (position < end && !Set.of("=", ";", "{").contains(code.get(position).text())) {
                position = code.get(position).is("(") ? closing(code, position) + 1 : position + 1;
            }
            return position;
        }

        /** The position of the bracket that opens the parameters of a declaration; negative without one. */
        private int openingOfParameters(int end) {
            var position = index;
            while (position < end) {
                if (!code.get(position).is("(")) {
                    position++;
                } else if (isOfAnnotation(code, position)) {
                    position = closing(code, position) + 1;
                } else {
                    return position;
                }
            }
            return -1;
        }

        private void readExecutable(String type, Header header, int parenthesis, Extent body) {
            var name = code.get(parenthesis - 1).text();
            var constructs = parenthesis - 1 == behindTypeParameters(code, index) && ("." + type).endsWith("." + name);
            header.parameters = parameters(inner(code, parenthesis));
            add(header, type, name, constructs ? MemberKind.CONSTRUCTOR : MemberKind.METHOD, body);
        }

        /** The fields of one declaration, which share what stands in front of the first name. */
        private void readFields(String type, int end, Header header, Header owner) {
            if (owner.isInterface()) {
                header.modifiers.addAll(Set.of(STATIC, FINAL));
            }
            var close = index;
            while (close < end && !code.get(close).is(";")) {
                close = isOpening(code.get(close)) ? closing(code, close) + 1 : close + 1;
            }
            close = Math.min(close, end);
            var declared = "";
            var first = Math.min(behindType(index), close);
            var from = first;
            for (var declarator : split(code.subList(first, close), ",")) {
                var equals = assignment(declarator);
                var name = nameBefore(declarator, equals);
                var to = from + declarator.size();
                if (from == first) {
                    declared = GuardConstructs.text(code.subList(header.from, from + name));
                }
                members.add(new Member(type, declarator.get(name).text(), MemberKind.FIELD, List.of(),
                        Set.copyOf(header.modifiers), Set.copyOf(header.annotations), declared,
                        from == first ? header.from : from, Math.min(from + equals + 1, to), to, header.javadoc));
                from = to + 1;
            }
            index = close + 1;
        }

        /** The place of the equals sign in front of the initial value, not one in an annotation; else the end. */
        private static int assignment(List<Token> declarator) {
            var place = 0;
            while (place < declarator.size() && !declarator.get(place).is("=")) {
                place = isOpening(declarator.get(place)) ? closing(declarator, place) + 1 : place + 1;
            }
            return Math.min(place, declarator.size());
        }

        /** The position behind a type and its arguments. */
        private int behindType(int position) {
            var next = position;
            while (next + 2 < code.size() && code.get(next + 1).is(".")) {
                next += 2;
            }
            return behindTypeParameters(code, next + 1);
        }

        /** The place of the name in front of a position, before the dimensions that can follow it. */
        private static int nameBefore(List<Token> tokens, int position) {
            var name = Math.max(0, position - 1);
            while (name > 1 && tokens.get(name).is("]") && tokens.get(name - 1).is("[")) {
                name -= 2;
            }
            return name;
        }

        private void add(Header header, String type, String name, MemberKind kind, Extent body) {
            members.add(new Member(type, name, kind, header.parameters, Set.copyOf(header.modifiers),
                    Set.copyOf(header.annotations), "", header.from, body.from(), body.to(), header.javadoc));
        }

        private static boolean isOpening(Token token) {
            return token.is("(") || token.is("{") || token.is("[");
        }

        private static List<Parameter> parameters(List<Token> tokens) {
            var parameters = new ArrayList<Parameter>();
            var start = 0;
            var angle = 0;
            var position = 0;
            while (position < tokens.size()) {
                var token = tokens.get(position);
                if (angle == 0 && token.is(",")) {
                    parameter(tokens.subList(start, position)).ifPresent(parameters::add);
                    start = position + 1;
                } else if (token.is("(")) {
                    position = closing(tokens, position);
                } else if (token.is("<")) {
                    angle++;
                } else if (token.is(">")) {
                    angle--;
                }
                position++;
            }
            parameter(tokens.subList(start, tokens.size())).ifPresent(parameters::add);
            return List.copyOf(parameters);
        }

        private static Optional<Parameter> parameter(List<Token> tokens) {
            var type = new StringBuilder();
            var demanded = false;
            var depth = 0;
            var position = 0;
            var name = nameBefore(tokens, tokens.size());
            if (tokens.size() < 2 || tokens.get(name).is("this")) {
                // no caller hands over the receiver
                return Optional.empty();
            }
            while (position < name) {
                var token = tokens.get(position);
                if (token.is("@")) {
                    position = nameOfAnnotation(tokens, position);
                    demanded |= depth == 0 && Set.of("NonNull", "NotNull", "NotBlank", "NotEmpty", "Valid")
                            .contains(tokens.get(position).text());
                    if (position + 1 < tokens.size() && tokens.get(position + 1).is("(")) {
                        position = closing(tokens, position + 1);
                    }
                } else if (!token.is(FINAL)) {
                    depth += switch (token.text()) {
                        case "<" -> 1;
                        case ">" -> -1;
                        default -> 0;
                    };
                    type.append(token.text());
                }
                position++;
            }
            tokens.stream().skip(name + 1L).map(Token::text).forEach(type::append);
            return Optional.of(new Parameter(type.toString(), tokens.get(name).text(), demanded));
        }
    }

    /**
     * @param literal a string literal or a text block with its quotes
     * @return its value, however its characters are written; as written when Java does not know one of its escapes
     */
    static String value(String literal) {
        var isBlock = literal.startsWith("\"\"\"");
        var quotes = isBlock ? 3 : 1;
        if (literal.length() < 2 * quotes) {
            return "";
        }
        var written = literal.substring(quotes, literal.length() - quotes);
        // the code of a character counts before any other escape, but not behind an escaped backslash
        var text = ESCAPE.matcher(written).replaceAll(found -> Matcher.quoteReplacement(found.group(1) == null
                ? found.group() : Character.toString(Integer.parseInt(found.group(1), 16))));
        try {
            return (isBlock ? text.substring(text.indexOf('\n') + 1).stripIndent() : text).translateEscapes();
        } catch (IllegalArgumentException _) {
            return written;
        }
    }

    /** From where to where a body goes; empty without one. */
    private record Extent(int from, int to) {
    }

    /** What stands in front of a declaration, and for a type what its members inherit. */
    private static final class Header {

        private final int from;
        private final @Nullable String javadoc;
        private final Set<String> modifiers = new HashSet<>();
        private final Set<String> annotations = new HashSet<>();
        private List<Parameter> components = List.of();
        private List<Parameter> parameters = List.of();
        private String keyword = "";

        private Header(int from, @Nullable String javadoc) {
            this.from = from;
            this.javadoc = javadoc;
        }

        private boolean isInterface() {
            return Set.of(INTERFACE, "@" + INTERFACE).contains(keyword);
        }
    }
}
