/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.BuildLogText;
import de.planmarshall.core.profile.CanonicalJson;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileRefusal;
import de.planmarshall.core.profile.ProfileStages;
import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.queue.ActivityEventMapping;
import de.planmarshall.core.queue.ActivityEventMapping.KindMapping;
import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.store.UsagePointers;

/**
 * Maps one line of a worker's output stream onto the closed activity kinds through the harness's
 * {@code headless.events} mapping (Client Profiles § What a Worker Does, Model Work § Output Read While the Worker
 * Runs).
 * <p>
 * A line that is not a JSON object, whose kind pointer names no mapped kind, or whose kind's required field is absent
 * or has the wrong JSON type, matches no mapping and is counted, never shown. A line whose kind matches is mapped
 * whole or not at all, so a half-mapped entry never reaches the journal.
 * <p>
 * The mapper reads only the pointers the profile declares: the tool's name and its target, never the whole argument
 * list, and the size and failure flag of a tool result, never its content. Where the profile's {@code size} pointer
 * names the content instead of a whole number, the mapper measures the content — the UTF-8 length of a text, the UTF-8
 * length of the JSON form of an array or an object — and keeps only the number, so the content goes neither into the
 * entry nor into a log. The journal masks what it writes; the mapper never copies an undeclared value. The mapper is given the line as the worker wrote it: it masks a text, a
 * target and a path whole before it cuts them to their bound, each for itself, so a credential in one line never costs
 * another line its entry, and a cut never takes from a credential what makes it recognisable.
 *
 * @since 0.1
 */
public final class ActivityEventMapper {

    /** The usage figure whose value is a number the harness reports, never not applicable. */
    private static final String COST_USD = "cost_usd";

    /** The keys of the usage pointers, the one figure list the profile stage and the turn read. */
    private static final List<String> USAGE_KEYS = ProfileStages.USAGE_FIGURES;

    /** The sentinel of a usage component the harness does not report. */
    private static final String UNMEASURED = "unmeasured";

    /** The sentinel of a usage component the harness has no such figure for. */
    private static final String NOT_APPLICABLE = "not_applicable";

    /** The compiled bound of entries one line may give: an array of blocks is cut at it. */
    public static final int MAX_ENTRIES_PER_LINE = 256;

    private final @Nullable ActivityEventMapping mapping;
    private final Map<String, String> usagePointers;
    private final UsagePointers pointers;

    /**
     * @param mapping       the harness's events mapping; {@code null} for a harness without an event stream
     * @param usagePointers the usage pointers of the profile, by usage column
     */
    public ActivityEventMapper(@Nullable ActivityEventMapping mapping, Map<String, String> usagePointers) {
        this.mapping = mapping;
        this.usagePointers = Map.copyOf(usagePointers);
        this.pointers = UsagePointers.builder().model(this.usagePointers.get(ProfileStages.MODEL)).build();
    }

    /** @return whether this harness maps any event */
    public boolean mapsEvents() {
        return mapping != null;
    }

    /**
     * Reads the model a line of the output stream was answered by, through the profile's {@code model} usage pointer.
     * <p>
     * The reading is independent of the events mapping: any line that carries the value answers it, whatever kind the
     * line maps to or whether it maps at all. The shipped {@code claude} declares the model of its {@code assistant}
     * lines, whose text it maps, while its turn is the {@code result} line. A line that is no JSON object, a pointer
     * that does not resolve and a value that is no identifier all read as not reported.
     *
     * @param line the line of the output stream
     * @return the identifier of the model, or empty when the line reports none
     */
    public Optional<String> servedModel(@Nullable String line) {
        if (line == null || line.isBlank()) {
            return Optional.empty();
        }
        JsonNode root;
        try {
            root = JsonDocument.parse(line.getBytes(StandardCharsets.UTF_8), "activity line");
        } catch (ProfileRefusal _) {
            return Optional.empty();
        }
        return pointers.readModel(root);
    }

    /**
     * Maps one line onto its activity entries, in the order of the line: a profile without the {@code blocks} member
     * (or a line in which its array does not stand) gives one entry per kind the line's kind value selects; a line
     * whose array stands gives the entries of the elements in the array's order, each element read through the block
     * kind pointer and the kind pointers in the element, and the line's own kind still gives its {@code turn} once
     * behind the elements when it selects that kind and no element gave one, because the usage and stop reason stay
     * pointers into the line. A value that selects more than one kind gives one entry per kind, in the closed order
     * {@code text}, {@code tool_call}, {@code tool_result}, {@code file_changed}, {@code turn}; a kind whose required
     * pointer resolves to nothing gives no entry. At most {@value #MAX_ENTRIES_PER_LINE} entries are answered per line.
     *
     * @param line the line of the output stream
     * @return the mapped entries in the order of the line; empty when the line matches no mapping
     */
    public List<Mapped> map(@Nullable String line) {
        return map(line, false);
    }

    /**
     * Maps one line as {@link #map(String)}, for a line that follows a text which left a key block open
     * ({@code SecretRedactor.leavesKeyBlockOpen}): a text is masked up to the end of that block, and what follows the
     * block in the same text stays, as it does in the text of the block's own line. The text blocks of one line are
     * redacted together, in their order, with their escape sequences stripped, so a marker, a credential shape or an
     * escape sequence split across two blocks still masks its value or is removed; the masked places are mapped back
     * to each block, so what stands before and behind a masked value stays in every block. {@link #wholeText(String)}
     * keeps the blocks apart by a line end for display, while the key-block state is read from the separator-free text
     * ({@link #keyBlockText(String)}) and the reply of a multi-block line masks the blocks together before the line ends
     * are added ({@link #replyText(String, boolean)}), so a label at the start of a block is not glued to the block
     * before it and a credential split over two blocks is still masked.
     *
     * @param line         one line of the output stream; {@code null} or blank maps to nothing
     * @param keyBlockOpen whether an earlier text of the same attempt left a key block open
     * @return the mapped entries in the order of the line; empty when the line matches no mapping
     */
    public List<Mapped> map(@Nullable String line, boolean keyBlockOpen) {
        var root = parseObject(line);
        if (root == null) {
            return List.of();
        }
        return admitted(root, keyBlockOpen).stream().map(Admitted::entry).toList();
    }

    /** One admitted entry and, for a changed path, the raw path the observation compares with git's. */
    private record Admitted(Mapped entry, @Nullable String rawPath) {
    }

    /**
     * The entries a line admits, in the order of the line, within the per-line bound; the same admission decides the
     * raw changed paths, so a path whose entry the bound drops is never registered as the harness's write.
     */
    private List<Admitted> admitted(JsonNode root, boolean keyBlockOpen) {
        var elements = blockElements(root);
        return elements != null ? admittedBlocks(root, elements, keyBlockOpen) : admittedLine(root, keyBlockOpen);
    }

    private @Nullable JsonNode blockElements(JsonNode root) {
        var blocks = mapping.blocks();
        if (blocks == null) {
            return null;
        }
        return resolve(root, blocks.pointer()).filter(JsonNode::isArray).orElse(null);
    }

    private List<Admitted> admittedBlocks(JsonNode root, JsonNode elements, boolean keyBlockOpen) {
        var lineKind = resolve(root, mapping.kindPointer()).flatMap(JsonNode::text).orElse(null);
        var texts = blockTexts(elements, keyBlockOpen);
        var admission = new BlockAdmission(
                lineKind != null && mapping.kindsOf(lineKind).contains(ActivityEntry.Kind.TURN), texts);
        for (var element : elements.elements()) {
            if (admission.full()) {
                break;
            }
            admission.admitElement(root, element);
        }
        if (admission.lineTurn && !admission.turnFromBlock) {
            var declaration = mapping.kinds().get(ActivityEntry.Kind.TURN);
            turn(root, declaration).ifPresent(entry -> admission.entries.add(new Admitted(entry, null)));
        }
        return List.copyOf(admission.entries);
    }

    /**
     * The redacted text of every text block of the line, in the order of the blocks, masked together so a marker or
     * credential split over two blocks still masks its value and an escape split over two blocks is removed.
     */
    private Map<JsonNode, String> blockTexts(JsonNode elements, boolean keyBlockOpen) {
        var textDeclaration = mapping.kinds().get(ActivityEntry.Kind.TEXT);
        var elementsWithText = new ArrayList<JsonNode>();
        var parts = new ArrayList<String>();
        for (var element : elements.elements()) {
            var kindValue = resolve(element, mapping.blocks().kindPointer()).flatMap(JsonNode::text).orElse(null);
            if (!mapping.kindsOf(kindValue).contains(ActivityEntry.Kind.TEXT)) {
                continue;
            }
            resolve(element, textDeclaration.textPointer()).flatMap(JsonNode::text)
                    .ifPresent(text -> {
                        elementsWithText.add(element);
                        parts.add(text);
                    });
        }
        var redacted = SecretRedactor.redactTextParts(parts, keyBlockOpen);
        var byElement = new IdentityHashMap<JsonNode, String>();
        for (var index = 0; index < elementsWithText.size(); index++) {
            byElement.put(elementsWithText.get(index), redacted.get(index));
        }
        return byElement;
    }

    private List<Admitted> admittedLine(JsonNode root, boolean keyBlockOpen) {
        var kindValue = resolve(root, mapping.kindPointer()).flatMap(JsonNode::text).orElse(null);
        var kinds = mapping.kindsOf(kindValue);
        var textDeclaration = mapping.kinds().get(ActivityEntry.Kind.TEXT);
        var keyBlocked = kinds.contains(ActivityEntry.Kind.TEXT)
                ? reportedText(root, textDeclaration)
                .map(text -> SecretRedactor.redactTextParts(List.of(text), keyBlockOpen).getFirst())
                .orElse(null)
                : null;
        var admitted = new ArrayList<Admitted>();
        for (var kind : kinds) {
            if (admitted.size() >= MAX_ENTRIES_PER_LINE) {
                break;
            }
            var declaration = mapping.kinds().get(kind);
            mapKind(kind, root, root, kind == ActivityEntry.Kind.TEXT ? keyBlocked : null)
                    .ifPresent(entry -> admitted.add(admitted(entry, kind, declaration, root)));
        }
        return List.copyOf(admitted);
    }

    /** The mutable admission of a line whose block array stands, carrying the turn slot and the text of each block. */
    private final class BlockAdmission {

        private final List<Admitted> entries = new ArrayList<>();
        private final boolean lineTurn;
        private final Map<JsonNode, String> texts;
        private int limit;
        private boolean turnFromBlock;

        private BlockAdmission(boolean lineTurn, Map<JsonNode, String> texts) {
            this.lineTurn = lineTurn;
            this.texts = texts;
            this.limit = lineTurn ? MAX_ENTRIES_PER_LINE - 1 : MAX_ENTRIES_PER_LINE;
        }

        private boolean full() {
            return entries.size() >= limit;
        }

        private void admitElement(JsonNode root, JsonNode element) {
            var kindValue = resolve(element, mapping.blocks().kindPointer()).flatMap(JsonNode::text).orElse(null);
            for (var kind : mapping.kindsOf(kindValue)) {
                if (full()) {
                    return;
                }
                admitKind(root, element, kind);
            }
        }

        private void admitKind(JsonNode root, JsonNode element, ActivityEntry.Kind kind) {
            var entry = mapKind(kind, element, root,
                    kind == ActivityEntry.Kind.TEXT ? texts.get(element) : null);
            if (entry.isEmpty()) {
                return;
            }
            entries.add(admitted(entry.get(), kind, mapping.kinds().get(kind), element));
            if (kind == ActivityEntry.Kind.TURN) {
                turnFromBlock = true;
                if (lineTurn) {
                    // The block supplied the line turn, so the reserved slot is free again.
                    limit = MAX_ENTRIES_PER_LINE;
                }
            }
        }
    }

    private static Admitted admitted(Mapped entry, ActivityEntry.Kind kind, KindMapping declaration,
            JsonNode fieldRoot) {
        var rawPath = kind == ActivityEntry.Kind.FILE_CHANGED
                ? resolve(fieldRoot, declaration.pathPointer()).flatMap(JsonNode::text)
                .map(path -> cutChars(path, ActivityEntry.PATH_BOUND)).orElse(null)
                : null;
        return new Admitted(entry, rawPath);
    }

    private Optional<Mapped> mapKind(ActivityEntry.Kind kind, JsonNode fieldRoot, JsonNode lineRoot,
            @Nullable String keyBlockedText) {
        return switch (kind) {
            case TEXT -> text(keyBlockedText);
            case TOOL_CALL -> toolCall(fieldRoot, mapping.kinds().get(kind));
            case TOOL_RESULT -> toolResult(fieldRoot, mapping.kinds().get(kind));
            case FILE_CHANGED -> fileChanged(fieldRoot, mapping.kinds().get(kind));
            case TURN -> turn(lineRoot, mapping.kinds().get(kind));
            default -> Optional.empty();
        };
    }

    private @Nullable JsonNode parseObject(@Nullable String line) {
        if (mapping == null || line == null || line.isBlank()) {
            return null;
        }
        try {
            var root = JsonDocument.parse(line.getBytes(StandardCharsets.UTF_8), "activity line");
            return root.isObject() ? root : null;
        } catch (ProfileRefusal _) {
            return null;
        }
    }

    /**
     * Reads the whole text of a line of the kind {@code text}, for the reply of a chat: a reply is not cut to the
     * activity's bound (State Catalogue, The Reply as It Is Written), while {@link #map(String)} cuts it. When the line
     * holds several text blocks, their texts are joined in the order of the line with a line end between them, so a
     * label at the start of one block is not glued to the end of the one before. The answer is whole only for a line
     * as the worker wrote it, which the activity pump alone holds ({@code WorkerActivityPump.ReplyFeed}): a line that
     * was masked before may no longer be a document.
     *
     * @param line the line of the output stream, unmasked
     * @return the joined text as the harness reported it, neither cut nor masked; empty for a line without text
     */
    public Optional<String> wholeText(@Nullable String line) {
        var root = parseObject(line);
        if (root == null) {
            return Optional.empty();
        }
        var elements = blockElements(root);
        return elements != null ? wholeBlockText(elements) : wholeLineText(root);
    }

    private Optional<String> wholeBlockText(JsonNode elements) {
        var texts = rawBlockParts(elements);
        return texts.isEmpty() ? Optional.empty() : Optional.of(String.join("\n", texts));
    }

    /**
     * The raw text of a line's text blocks joined without a separator, as the masking passes see it: a marker or
     * credential split over two blocks must stay recognizable, so the open key block behind the line is derived from
     * this text and never from the line-end-joined text of the reply.
     *
     * @param line the line of the output stream, unmasked
     * @return the separator-free text of the line's text blocks, empty for a line without text
     */
    Optional<String> keyBlockText(@Nullable String line) {
        var root = parseObject(line);
        if (root == null) {
            return Optional.empty();
        }
        var elements = blockElements(root);
        if (elements == null) {
            return wholeLineText(root);
        }
        var texts = rawBlockParts(elements);
        return texts.isEmpty() ? Optional.empty() : Optional.of(String.join("", texts));
    }

    /**
     * The text a reply of a chat is fed for one line: the text blocks joined with a line end, so a label at the start
     * of one block stays recognizable, while the blocks of a multi-block line are masked together before the separators
     * are added, so a credential or key-block marker split over two blocks is masked in the reply. A line with one
     * text block is handed over as written while no key block is open, so the reply's growing mask sees the raw piece.
     *
     * @param line the line of the output stream, unmasked
     * @param open whether a key block was open before the line
     * @return the text fed to the reply sink, empty for a line without text
     */
    Optional<String> replyText(@Nullable String line, boolean open) {
        var root = parseObject(line);
        if (root == null) {
            return Optional.empty();
        }
        var elements = blockElements(root);
        if (elements == null) {
            var whole = wholeLineText(root);
            return open ? whole.map(text -> SecretRedactor.redactTextParts(List.of(text), true).getFirst()) : whole;
        }
        var parts = rawBlockParts(elements);
        if (parts.isEmpty()) {
            return Optional.empty();
        }
        if (parts.size() == 1 && !open) {
            return Optional.of(parts.getFirst());
        }
        return Optional.of(String.join("\n", SecretRedactor.redactTextParts(parts, open)));
    }

    private List<String> rawBlockParts(JsonNode elements) {
        var texts = new ArrayList<String>();
        for (var element : elements.elements()) {
            texts.addAll(blockTexts(element));
        }
        return texts;
    }

    private List<String> blockTexts(JsonNode element) {
        var kindValue = resolve(element, mapping.blocks().kindPointer()).flatMap(JsonNode::text).orElse(null);
        var texts = new ArrayList<String>();
        for (var kind : mapping.kindsOf(kindValue)) {
            if (kind == ActivityEntry.Kind.TEXT) {
                resolve(element, mapping.kinds().get(kind).textPointer()).flatMap(JsonNode::text)
                        .ifPresent(texts::add);
            }
        }
        return texts;
    }

    private Optional<String> wholeLineText(JsonNode root) {
        var joined = new StringBuilder();
        var found = false;
        var kindValue = resolve(root, mapping.kindPointer()).flatMap(JsonNode::text).orElse(null);
        for (var kind : mapping.kindsOf(kindValue)) {
            if (kind == ActivityEntry.Kind.TEXT) {
                var text = reportedText(root, mapping.kinds().get(kind));
                if (text.isPresent()) {
                    joined.append(text.get());
                    found = true;
                }
            }
        }
        return found ? Optional.of(joined.toString()) : Optional.empty();
    }

    /**
     * Reads the paths of the {@code file_changed} entries the line admits, as the harness reported them, in the order
     * of the line, for the file-change observation, which compares them with the paths git names and writes nothing of
     * them: a masked path would no longer match, and the same write would be reported twice. The admission is the one
     * of {@link #map(String)}, so a path whose entry the per-line bound drops is not registered.
     *
     * @param line the line of the output stream, unmasked
     * @return the paths, cut to their bound and not masked; empty for a line without a changed path
     */
    public List<String> changedPaths(@Nullable String line) {
        var root = parseObject(line);
        if (root == null) {
            return List.of();
        }
        return admitted(root, false).stream().map(Admitted::rawPath).filter(Objects::nonNull).toList();
    }

    private static Optional<String> reportedText(JsonNode root, KindMapping declaration) {
        return resolve(root, declaration.textPointer()).flatMap(JsonNode::text);
    }

    private static Optional<Mapped> text(@Nullable String redactedText) {
        if (redactedText == null) {
            return Optional.empty();
        }
        var text = redactedText;
        var codePoints = text.codePointCount(0, text.length());
        var truncated = codePoints > ActivityEntry.TEXT_BOUND;
        var cut = truncated
                ? text.substring(0, text.offsetByCodePoints(0, ActivityEntry.TEXT_BOUND))
                : text;
        return Optional.of(Mapped.builder()
                .kind(ActivityEntry.Kind.TEXT)
                .text(cut)
                .truncated(truncated)
                .tool(null)
                .result(null)
                .path(null)
                .stopReason(null)
                .usage(null)
                .build());
    }

    private Optional<Mapped> toolCall(JsonNode root, KindMapping declaration) {
        var tool = resolve(root, declaration.toolPointer()).flatMap(JsonNode::text).orElse(null);
        if (tool == null || tool.isEmpty() || tool.length() > 128) {
            return Optional.empty();
        }
        @Nullable String target = null;
        for (var pointer : declaration.targetPointers()) {
            var found = resolve(root, pointer).flatMap(JsonNode::text).orElse(null);
            if (found != null) {
                target = cutChars(masked(found), 1000);
                break;
            }
        }
        return Optional.of(Mapped.builder()
                .kind(ActivityEntry.Kind.TOOL_CALL)
                .text(null)
                .truncated(false)
                .tool(new ActivityEntry.Tool(tool, target))
                .result(null)
                .callId(callId(root, declaration).orElse(null))
                .path(null)
                .stopReason(null)
                .usage(null)
                .build());
    }

    /**
     * Reads the size and the failure flag of a tool result, never its content. The pointer {@code size} names the size
     * as a whole number, or the content the harness reported without a size: the length of the UTF-8 form of a text,
     * or the length of the JSON form of an array or an object. The content itself goes nowhere, neither into the entry
     * nor into a log. Any other value names no size and gives no entry.
     */
    private Optional<Mapped> toolResult(JsonNode root, KindMapping declaration) {
        var size = resultSize(resolve(root, declaration.sizePointer()).orElse(null));
        if (size < 0) {
            return Optional.empty();
        }
        var failed = false;
        if (declaration.isErrorPointer() != null) {
            failed = resolve(root, declaration.isErrorPointer()).flatMap(JsonNode::booleanValue).orElse(false);
        }
        return Optional.of(Mapped.builder()
                .kind(ActivityEntry.Kind.TOOL_RESULT)
                .text(null)
                .truncated(false)
                .tool(null)
                .result(new ActivityEntry.Result(size, failed))
                .callId(callId(root, declaration).orElse(null))
                .path(null)
                .stopReason(null)
                .usage(null)
                .build());
    }

    /**
     * @param sizeNode the value the {@code size} pointer names; {@code null} when it names nothing
     * @return the whole-number size, the UTF-8 length of a text, or the UTF-8 length of the JSON form of an array or
     *         an object; {@code -1} for any other value
     */
    private static int resultSize(@Nullable JsonNode sizeNode) {
        if (sizeNode == null) {
            return -1;
        }
        if (sizeNode.isInteger()) {
            var size = sizeNode.integerValue().orElse(-1);
            return size < 0 || size > Integer.MAX_VALUE ? -1 : (int) size;
        }
        if (sizeNode.isString()) {
            return sizeNode.text().orElseThrow().getBytes(StandardCharsets.UTF_8).length;
        }
        if (sizeNode.isArray() || sizeNode.isObject()) {
            return CanonicalJson.write(sizeNode).getBytes(StandardCharsets.UTF_8).length;
        }
        return -1;
    }

    /**
     * Reads the harness's own id of a call. It is optional on the line as in the profile: an id that is absent, no text,
     * empty or longer than its bound leaves the entry without one and never drops the entry. A longer id is not cut,
     * because two cut ids could name one call.
     */
    private static Optional<String> callId(JsonNode root, KindMapping declaration) {
        if (declaration.callIdPointer() == null) {
            return Optional.empty();
        }
        return resolve(root, declaration.callIdPointer()).flatMap(JsonNode::text)
                .filter(ActivityEntry::isCallId);
    }

    private Optional<Mapped> fileChanged(JsonNode root, KindMapping declaration) {
        var path = resolve(root, declaration.pathPointer()).flatMap(JsonNode::text).orElse(null);
        if (path == null) {
            return Optional.empty();
        }
        return Optional.of(Mapped.builder()
                .kind(ActivityEntry.Kind.FILE_CHANGED)
                .text(null)
                .truncated(false)
                .tool(null)
                .result(null)
                .path(cutChars(masked(path), 1000))
                .stopReason(null)
                .usage(null)
                .build());
    }

    /**
     * A value of a line with its escape sequences removed and its credentials masked. The mapper reads lines as the
     * worker wrote them, and a cut can take from a credential what makes it recognisable (the {@code @} behind the
     * password of a URL), so a value is masked whole, before it is cut to its bound.
     */
    private static String masked(String value) {
        return SecretRedactor.redactText(BuildLogText.stripAnsi(value)).orElse(value);
    }

    /** Cuts by UTF-16 units, never splitting a surrogate pair: a target's or path's bound is its {@code length()}. */
    private static String cutChars(String value, int bound) {
        if (value.length() <= bound) {
            return value;
        }
        var end = Character.isHighSurrogate(value.charAt(bound - 1)) ? bound - 1 : bound;
        return value.substring(0, end);
    }

    private Optional<Mapped> turn(JsonNode root, KindMapping declaration) {
        var stopReason = declaration.stopReasonPointer() == null
                ? null
                : resolve(root, declaration.stopReasonPointer()).flatMap(JsonNode::text)
                .map(ActivityEventMapper::stopReason).orElse(null);
        return Optional.of(Mapped.builder()
                .kind(ActivityEntry.Kind.TURN)
                .text(null)
                .truncated(false)
                .tool(null)
                .result(null)
                .path(null)
                .stopReason(stopReason)
                .usage(usage(root))
                .build());
    }

    /**
     * Reads the usage figures through the profile's usage pointers: the five token components, the tool calls and the
     * harness-reported cost. A pointer that is absent or names no value is {@code unmeasured}; the profile's own
     * {@code not_applicable} mark is kept.
     */
    private String usage(JsonNode root) {
        var members = new LinkedHashMap<String, JsonNode>();
        for (var key : USAGE_KEYS) {
            var pointer = usagePointers.get(key);
            members.put(key, usageComponent(key, root, pointer));
        }
        return CanonicalJson.write(JsonNode.object(members));
    }

    private static JsonNode usageComponent(String key, JsonNode root, @Nullable String pointer) {
        if (pointer == null) {
            return JsonNode.string(UNMEASURED);
        }
        if (NOT_APPLICABLE.equals(pointer)) {
            // The cost is a number or unmeasured in the row schema, never not_applicable.
            return JsonNode.string(COST_USD.equals(key) ? UNMEASURED : NOT_APPLICABLE);
        }
        var value = resolve(root, pointer).orElse(null);
        if (value == null) {
            return JsonNode.string(UNMEASURED);
        }
        if (COST_USD.equals(key)) {
            return value.isNumber() ? value : JsonNode.string(UNMEASURED);
        }
        return value.isInteger() ? value : JsonNode.string(UNMEASURED);
    }

    /**
     * @param value the stop reason the harness reported
     * @return the closed value; {@code other} for any other text
     */
    public static ActivityEntry.StopReason stopReason(String value) {
        return ActivityEntry.StopReason.fromWireName(value).orElse(ActivityEntry.StopReason.OTHER);
    }

    /**
     * Resolves an RFC 6901 JSON pointer against a value.
     *
     * @param root    the value
     * @param pointer the pointer, or {@code null}
     * @return the value the pointer names, or empty
     */
    public static Optional<JsonNode> resolve(JsonNode root, @Nullable String pointer) {
        if (pointer == null || pointer.isEmpty()) {
            return Optional.of(root);
        }
        if (!pointer.startsWith("/")) {
            return Optional.empty();
        }
        var current = root;
        for (var raw : pointer.substring(1).split("/", -1)) {
            if (!validEscape(raw)) {
                // A malformed escape is no JSON Pointer: it names no member, so the pointer reads as absent.
                return Optional.empty();
            }
            var token = raw.replace("~1", "/").replace("~0", "~");
            current = child(current, token).orElse(null);
            if (current == null) {
                return Optional.empty();
            }
        }
        return Optional.of(current);
    }

    /**
     * @param token one reference token
     * @return whether every {@code ~} in it introduces {@code 0} or {@code 1}, as RFC 6901 requires
     */
    private static boolean validEscape(String token) {
        for (var index = 0; index < token.length(); index++) {
            if (token.charAt(index) == '~'
                    && (index + 1 >= token.length() || (token.charAt(index + 1) != '0'
                    && token.charAt(index + 1) != '1'))) {
                return false;
            }
        }
        return true;
    }

    private static Optional<JsonNode> child(JsonNode node, String token) {
        if (node.isObject()) {
            return node.member(token);
        }
        if (!node.isArray()) {
            return Optional.empty();
        }
        try {
            var index = Integer.parseInt(token);
            var elements = node.elements();
            return index < 0 || index >= elements.size() ? Optional.empty() : Optional.of(elements.get(index));
        } catch (NumberFormatException _) {
            return Optional.empty();
        }
    }

    /**
     * One line mapped onto the activity kinds, before the journal stamps its sequence, attempt and instant.
     *
     * @param kind      the kind
     * @param text      the cut text; {@code text} only
     * @param truncated whether the text was cut
     * @param tool      the tool call; {@code tool_call} only
     * @param result    the tool result; {@code tool_result} only
     * @param callId    the harness's id of the call; {@code tool_call} and {@code tool_result} only, {@code null} where
     *                  the harness reports none
     * @param path      the changed path; {@code file_changed} only
     * @param stopReason the stop reason; {@code turn} only
     * @param usage     the usage object as raw JSON text; {@code turn} only
     * @since 0.1
     */
    @Builder
    public record Mapped(ActivityEntry.Kind kind, @Nullable String text, boolean truncated,
    ActivityEntry.@Nullable Tool tool, ActivityEntry.@Nullable Result result, @Nullable String callId, @Nullable String path,
    ActivityEntry.@Nullable StopReason stopReason, @Nullable String usage) {
    }
}
