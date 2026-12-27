/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.screening;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.IngestionValidationPort;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.IdentifierCounters;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PendingEntryStore;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.SourceManifest;
import de.planmarshall.core.store.SourceManifest.Source;
import de.planmarshall.core.store.SourceManifest.SourceFile;
import de.planmarshall.core.store.SourceManifest.Trust;
import de.planmarshall.core.store.SourceManifest.Verdict;
import de.planmarshall.core.store.StoreDigest;
import de.planmarshall.core.store.StoreIntegrity;
import de.planmarshall.core.store.StoreSnapshot;
import de.planmarshall.workflow.screening.PullRequestFlags.Flag;
import de.planmarshall.workflow.screening.ScreenerAnswer.ItemVerdict;
import de.planmarshall.workflow.screening.ScreenerAnswer.Lost;
import de.planmarshall.workflow.screening.ScreenerAnswer.Returned;
import de.planmarshall.workflow.screening.ScreeningVerdicts.Decision;
import de.planmarshall.workflow.screening.ScreeningVerdicts.Span;

/**
 * The screening of a stored source of a start (Model Work § Screened Once Stored; PM-SEC-1). {@link #open} builds the
 * batch from the stored files, the caller has one fresh screener judge each part, and {@link #settle} writes the verdict
 * into the manifest beside the source, whose files never change. {@link #read} is the one way a model gets the text of
 * an external source, and it hands out nothing before the verdict is {@code clean} or the operator accepted it.
 * <p>
 * It fails closed: a screener that failed leaves the source {@code unscreened} with the cause, which is never
 * {@code suspicious}, and no path writes {@code clean} without a returned verdict on every file. The cause is not in
 * the manifest; it is a fact of the wait the caller enters.
 * <p>
 * The verdicts stand in the entry's manifest, so an entry whose stores were edited by hand is not worked with: every
 * method verifies it first, and refuses with an {@link IllegalStateException}, {@link #read} with a withheld source.
 * <p>
 * Every method opens its own transaction of the workspace scope, so none is called inside one.
 *
 * @since 0.1
 */
public final class SourceScreening {

    /** The cause of a source whose stored file is gone or no longer has the digest of the manifest. */
    public static final String STORED_FILE_CHANGED = "stored_file_changed";

    /** The cause of a source one of whose files was in no answer, for example after a settle of another batch. */
    public static final String VERDICT_MISSING = "verdict_missing";

    /** The reason of an entry one of whose stores was edited outside a transaction, its manifest included. */
    public static final String ENTRY_CHANGED = "entry_changed";

    private static final String PARAM_ENTRY_ID = "entryId";
    private static final String PARAM_SOURCE_ID = "sourceId";
    private static final String PARAM_DIGEST = "digest";
    private static final String LESSON_STORE = "lesson-store";

    private final Ports ports;
    private final JournalScope workspace;

    /**
     * What the flow works with.
     *
     * @param projectId  the project, which the operator report names
     * @param workspace  the workspace scope of the project
     * @param entries    the pending entries of the same scope
     * @param validation the level-1 validator, whose delimiters enclose a text
     * @param verdicts   the verdict cache of the scope
     * @param reports    the reports to the operator
     * @param locks      the locks
     * @param audit      the audit log
     * @param clock      the clock of the transactions
     * @since 0.1
     */
    @Builder
    public record Ports(String projectId, JournalScope workspace, PendingEntryStore entries,
    IngestionValidationPort validation, ScreeningVerdicts verdicts, ReportSink reports, LockManager locks,
    AuditSink audit, Clock clock) {

        /** @throws NullPointerException if a component is {@code null} */
        public Ports {
            Objects.requireNonNull(projectId, "projectId");
            Objects.requireNonNull(workspace, "workspace");
            Objects.requireNonNull(entries, "entries");
            Objects.requireNonNull(validation, "validation");
            Objects.requireNonNull(verdicts, "verdicts");
            Objects.requireNonNull(reports, "reports");
            Objects.requireNonNull(locks, "locks");
            Objects.requireNonNull(audit, "audit");
            Objects.requireNonNull(clock, "clock");
        }
    }

    /**
     * What there is to do for a source.
     *
     * @since 0.1
     */
    public sealed interface Opened permits ToScreen, Settled {
    }

    /**
     * The files without a cached verdict wait for the screener, one task per {@link SourceBatch#parts() part}.
     *
     * @param batch the batch
     * @since 0.1
     */
    public record ToScreen(SourceBatch batch) implements Opened {
    }

    /**
     * Where the source stands, with nothing left for a screener to do now.
     *
     * @since 0.1
     */
    public sealed interface Settled extends Opened permits Clean, Flagged, Unscreened, Undisturbed {
    }

    /**
     * The source is {@code clean}.
     *
     * @since 0.1
     */
    public record Clean() implements Settled {
    }

    /**
     * The source is {@code suspicious} and waits for the operator.
     *
     * @param spans  the flagged spans by file, for the operator and never for a model; none for a file whose verdict is
     *               not in the cache any more, as after a restart
     * @param flags  the changed files of a pull request that hold it
     * @param digest the digest of the source as it is shown, which {@link #accept} takes back
     * @since 0.1
     */
    public record Flagged(Map<String, List<Span>> spans, List<Flag> flags, String digest) implements Settled {

        /** @throws NullPointerException if a component is {@code null} */
        public Flagged {
            spans = Map.copyOf(Objects.requireNonNull(spans, "spans"));
            flags = List.copyOf(Objects.requireNonNull(flags, "flags"));
            Objects.requireNonNull(digest, PARAM_DIGEST);
        }
    }

    /**
     * The source stays {@code unscreened} and waits for the operator, who tries again, removes it or accepts it.
     *
     * @param cause  why it has no verdict
     * @param detail what to show the operator, or {@code null}
     * @param flags  the changed files of a pull request that an acceptance covers too
     * @param digest the digest of the source as it is shown, which {@link #accept} takes back
     * @since 0.1
     */
    @Builder
    public record Unscreened(String cause, @Nullable String detail, List<Flag> flags, String digest)
            implements Settled {

        /** @throws NullPointerException if the cause, the flags or the digest is {@code null} */
        public Unscreened {
            Objects.requireNonNull(cause, "cause");
            flags = List.copyOf(Objects.requireNonNull(flags, "flags"));
            Objects.requireNonNull(digest, PARAM_DIGEST);
        }
    }

    /**
     * Nothing was changed: the source needs no screening, is released already, or was removed.
     *
     * @param verdict {@code clean} or {@code accepted}; {@code null} for a source that is never screened or is not there
     * @since 0.1
     */
    public record Undisturbed(@Nullable Verdict verdict) implements Settled {
    }

    /**
     * What a model gets of a source.
     *
     * @since 0.1
     */
    public sealed interface Reading permits Delivered, Withheld, NotGuarded {
    }

    /**
     * The files of an external source, still marked untrusted.
     *
     * @param texts the text of each file between its spotlighting delimiters, by path
     * @since 0.1
     */
    public record Delivered(Map<String, String> texts) implements Reading {

        /** @throws NullPointerException if the texts are {@code null} */
        public Delivered {
            texts = Map.copyOf(Objects.requireNonNull(texts, "texts"));
        }
    }

    /**
     * The model gets nothing.
     *
     * @param reason the verdict that withholds the source, {@link #STORED_FILE_CHANGED}, {@link #ENTRY_CHANGED}, or
     *               {@code unknown_source}
     * @since 0.1
     */
    public record Withheld(String reason) implements Reading {

        /** @throws NullPointerException if the reason is {@code null} */
        public Withheld {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * The source comes from this machine: the caller reads its files by its own rules.
     *
     * @param trust its trust
     * @since 0.1
     */
    public record NotGuarded(Trust trust) implements Reading {
    }

    /** One stored file that a model may read once the source is released, with its content. */
    private record Text(SourceFile file, String content) {
    }

    /** @param ports what the flow works with */
    public SourceScreening(Ports ports) {
        this.ports = Objects.requireNonNull(ports, "ports");
        this.workspace = ports.workspace();
    }

    /**
     * Opens the screening of an {@code unscreened} source, and opens it again for a retry or after a restart: the files
     * that have a verdict in the cache are left out, and nothing is fetched. A source all of whose files have one is
     * settled at once, and a {@code suspicious} one is answered {@link Flagged} again, so that the operator can still
     * be shown what an acceptance covers.
     *
     * @param entryId  the entry
     * @param sourceId the source
     * @return the batch for the screener, or where the source stands
     */
    public Opened open(EntryId entryId, String sourceId) {
        var source = unscreened(entryId, sourceId);
        if (source.isEmpty()) {
            return standing(entryId, sourceId);
        }
        var texts = texts(entryId, source.get());
        if (texts.isEmpty()) {
            return changed(entryId, source.get());
        }
        var items = new ArrayList<SourceBatch.Item>();
        for (var text : texts.get()) {
            if (ports.verdicts().decision(text.file().sha256()).isEmpty()) {
                items.add(item(source.get(), text, items.size() + 1));
            }
        }
        if (items.isEmpty()) {
            return conclude(entryId, sourceId);
        }
        return new ToScreen(new SourceBatch("BT-" + nextBatchNumber(), items));
    }

    /**
     * Settles the screening from what the screener tasks came back with. What a screener returned is cached before
     * anything is decided, so a retry after a failed part screens only the rest.
     *
     * @param entryId  the entry
     * @param sourceId the source
     * @param batch    the batch {@link #open} built for the source
     * @param answers  one answer per part, in the order of {@link SourceBatch#parts()}
     * @return where the source stands
     * @throws IllegalArgumentException if there is not one answer per part
     */
    public Settled settle(EntryId entryId, String sourceId, SourceBatch batch, List<ScreenerAnswer> answers) {
        Objects.requireNonNull(entryId, PARAM_ENTRY_ID);
        Objects.requireNonNull(sourceId, PARAM_SOURCE_ID);
        var parts = Objects.requireNonNull(batch, "batch").parts();
        if (Objects.requireNonNull(answers, "answers").size() != parts.size()) {
            throw new IllegalArgumentException("A batch of %d parts has %d answers".formatted(parts.size(),
                    answers.size()));
        }
        @Nullable Lost lost = null;
        var disordered = false;
        for (var index = 0; index < parts.size(); index++) {
            switch (answers.get(index)) {
                case Lost failed -> lost = lost == null ? failed : lost;
                case Returned returned -> disordered |= !keep(parts.get(index), returned);
            }
        }
        if (lost != null) {
            return stayUnscreened(entryId, sourceId, lost);
        }
        return disordered ? unscreened(entryId, sourceId).map(source -> flag(entryId, source))
                .orElseGet(() -> standing(entryId, sourceId)) : conclude(entryId, sourceId);
    }

    /**
     * Records the operator's word that a flagged or an unscreened source is used although it is untrusted. The text
     * stays marked untrusted, and the acceptance is audited with its reason. Of a pull request it covers the diffs that
     * were shown: a changed file flagged without a diff and a cut list of changed files are covered by none, so
     * {@link #recheck} keeps answering them and the removal of the source is the operator's one way out. A held pull
     * request whose {@code flagged-changes.json} is gone or damaged has no diffs to show, so nothing of it is accepted:
     * it is answered {@link Unscreened} with {@link #STORED_FILE_CHANGED}, and the operator removes it and adds it again.
     * <p>
     * The word is about the source the operator was shown. Where one with other files stands under the id by now, because
     * it was removed and added again, nothing is accepted and nothing is audited: the caller shows the source again.
     *
     * @param entryId  the entry
     * @param sourceId the source
     * @param digest   the digest the operator was shown, {@link Flagged#digest()} or {@link Unscreened#digest()}
     * @param reason   the operator's reason, 1 to {@link SourceManifest#MAX_VERDICT_REASON} characters
     * @param operator who accepts it: the channel, the paired device of the web app, and the principal
     * @return the verdict the source had; empty if it offers no acceptance, is not the one that was shown or has lost
     *         the diffs that hold it, and then nothing was changed
     * @throws IllegalArgumentException if the reason is blank or too long, or the device does not fit the channel
     */
    public Optional<Verdict> accept(EntryId entryId, String sourceId, String digest, String reason,
            AuditEvent.ActingOperator operator) {
        Objects.requireNonNull(digest, PARAM_DIGEST);
        Objects.requireNonNull(reason, "reason");
        PlanPauseRecord.requireSource(Objects.requireNonNull(operator, "operator").channel(), operator.deviceId());
        return write(entryId, sourceId, (transaction, manifest, source) -> {
            var before = source.verdict();
            if (before != Verdict.SUSPICIOUS && before != Verdict.UNSCREENED || !digest.equals(digest(source))
                    || diffsLost(entryId, source)) {
                return Optional.empty();
            }
            ports.entries().replaceSources(transaction, entryId,
                    manifest.withVerdict(sourceId, Verdict.ACCEPTED, reason));
            var accepted = AuditEvent.AcceptedSource.builder().entryId(entryId.value()).sourceId(sourceId)
                    .sha256(digest).verdict(before.wireName()).build();
            transaction.owe(AuditEvent.screenAccepted(accepted, reason, operator,
                    transaction.recordId().value()));
            return Optional.of(before);
        });
    }

    /**
     * Reads a source for a model other than the screener.
     *
     * @param entryId  the entry
     * @param sourceId the source
     * @return its texts, or why there are none for a model
     */
    public Reading read(EntryId entryId, String sourceId) {
        Objects.requireNonNull(entryId, PARAM_ENTRY_ID);
        Objects.requireNonNull(sourceId, PARAM_SOURCE_ID);
        final Optional<Source> found;
        try (var lock = ports.locks().openTransaction()) {
            lock.acquire(workspace.lockKey());
            found = ports.entries().verifiedSources(lock, entryId, ports.audit())
                    .flatMap(manifest -> manifest.source(sourceId));
            if (edited(lock, entryId)) {
                return new Withheld(ENTRY_CHANGED);
            }
        }
        if (found.isEmpty()) {
            return new Withheld("unknown_source");
        }
        var source = found.get();
        if (source.trust() != Trust.UNTRUSTED) {
            return new NotGuarded(source.trust());
        }
        var verdict = Objects.requireNonNull(source.verdict(), "an untrusted source has a verdict");
        if (verdict != Verdict.CLEAN && verdict != Verdict.ACCEPTED) {
            return new Withheld(verdict.wireName());
        }
        var texts = texts(entryId, source);
        if (texts.isEmpty()) {
            return new Withheld(STORED_FILE_CHANGED);
        }
        var delivered = new HashMap<String, String>();
        texts.get().forEach(text -> delivered.put(text.file().path(), ports.validation().enclose(text.content())));
        return new Delivered(delivered);
    }

    /**
     * Compares the head of a pull request the operator did not author with what the operator accepted: before a worker
     * runs on the head and before a plan adopts it. The accepted head itself is compared like any later one, because an
     * acceptance covers the diffs that were shown and not the commit: a file whose diff the forge did not answer and a
     * cut list of changed files stay with the operator.
     * <p>
     * This form reads the pending entry, so it is the one for the time before the creation, which deletes the entry. From
     * then on {@link PlanSourceScreening#recheck} answers over what the plan holds, and only there a diff flagged again
     * can be accepted: here the source is removed and added again.
     *
     * @param entryId  the entry
     * @param sourceId the pull request source
     * @param change   the changed files of the head to use
     * @param diffs    the diffs of {@link PullRequestFlags#pathsToShow} at that head, by path
     * @return the changed files that wait for the operator; empty for a head whose flagged files all have exactly the
     *         accepted diff. It speaks of the changed files alone: whether the source is released at all is the answer
     *         of {@link #read}
     */
    public List<Flag> recheck(EntryId entryId, String sourceId, PullRequestChange change, Map<String, String> diffs) {
        var shown = source(entryId, sourceId).filter(source -> source.verdict() == Verdict.ACCEPTED)
                .flatMap(source -> flaggedChanges(entryId, source));
        return PullRequestFlags.flags(change, diffs, shown.map(FlaggedChanges::acceptances).orElse(List.of()));
    }

    // ---------------------------------------------------------------- the verdict

    /** Caches what the part's screener returned; {@code false}, and nothing cached, unless it judged each item once. */
    private boolean keep(SourceBatch part, Returned returned) {
        var asked = part.items().stream().map(SourceBatch.Item::itemId).sorted().toList();
        if (!returned.items().stream().map(ItemVerdict::itemId).sorted().toList().equals(asked)) {
            return false;
        }
        var byItem = new HashMap<String, ItemVerdict>();
        returned.items().forEach(verdict -> byItem.put(verdict.itemId(), verdict));
        for (var item : part.items()) {
            var verdict = Objects.requireNonNull(byItem.get(item.itemId()));
            ports.verdicts().keep(item.sha256(), new Decision(verdict.verdict(), verdict.spans()));
        }
        return true;
    }

    /** The verdict of the source from the cached verdict of every one of its files. */
    private Settled conclude(EntryId entryId, String sourceId) {
        var source = unscreened(entryId, sourceId);
        if (source.isEmpty()) {
            return standing(entryId, sourceId);
        }
        var suspicious = false;
        for (var file : readable(source.get())) {
            var decision = ports.verdicts().decision(file.sha256());
            if (decision.isEmpty()) {
                return stays(entryId, source.get(), VERDICT_MISSING, file.path());
            }
            suspicious |= decision.get().verdict() == ScreeningVerdicts.Verdict.SUSPICIOUS;
        }
        if (diffsLost(entryId, source.get())) {
            return changed(entryId, source.get());
        }
        if (suspicious || FlaggedChanges.heldBack(source.get())) {
            return flag(entryId, source.get());
        }
        if (texts(entryId, source.get()).isEmpty()) {
            // The verdicts are of the texts the manifest names, and a file is not that text any more
            return changed(entryId, source.get());
        }
        return decide(entryId, source.get(), Verdict.CLEAN) ? new Clean() : undecided(entryId, sourceId);
    }

    private Settled flag(EntryId entryId, Source judged) {
        var sourceId = judged.sourceId();
        if (!decide(entryId, judged, Verdict.SUSPICIOUS)) {
            return undecided(entryId, sourceId);
        }
        // After the commit and at most once: a stop in between leaves the wait, which the entry's verdict shows
        ports.reports().report(ReportKind.SOURCE_FLAGGED, ReportFrom.project(ports.projectId()),
                Map.of("source_id", sourceId), Map.of("entry_id", entryId.value(), "source_id", sourceId), null);
        return shown(entryId, judged);
    }

    /**
     * Writes the verdict of a source that has none yet; {@code false} if it has one by now, is gone, or is another one of
     * the same id: a source removed and added again since it was judged was never screened.
     */
    private boolean decide(EntryId entryId, Source judged, Verdict verdict) {
        var sourceId = judged.sourceId();
        return write(entryId, sourceId, (transaction, manifest, source) -> {
            if (source.verdict() != Verdict.UNSCREENED || !source.files().equals(judged.files())) {
                return Optional.<Verdict>empty();
            }
            ports.entries().replaceSources(transaction, entryId, manifest.withVerdict(sourceId, verdict, null));
            return Optional.of(verdict);
        }).isPresent();
    }

    /** Where a source stands whose verdict was not written: one that replaced the judged one waits for its own. */
    private Settled undecided(EntryId entryId, String sourceId) {
        return unscreened(entryId, sourceId).<Settled>map(source -> changed(entryId, source))
                .orElseGet(() -> standing(entryId, sourceId));
    }

    private Settled stayUnscreened(EntryId entryId, String sourceId, Lost lost) {
        return unscreened(entryId, sourceId)
                .<Settled>map(source -> stays(entryId, source, lost.cause(), lost.detail()))
                .orElseGet(() -> standing(entryId, sourceId));
    }

    private Unscreened changed(EntryId entryId, Source source) {
        return stays(entryId, source, STORED_FILE_CHANGED, null);
    }

    private Unscreened stays(EntryId entryId, Source source, String cause, @Nullable String detail) {
        return new Unscreened(cause, detail, flags(entryId, source), digest(source));
    }

    /** Where a source stands that waits for no verdict: a flagged one is shown again, as often as it is asked for. */
    private Settled standing(EntryId entryId, String sourceId) {
        var source = source(entryId, sourceId);
        return source.filter(found -> found.verdict() == Verdict.SUSPICIOUS)
                .<Settled>map(found -> diffsLost(entryId, found) ? changed(entryId, found) : shown(entryId, found))
                .orElseGet(() -> new Undisturbed(source.map(Source::verdict).orElse(null)));
    }

    /**
     * Whether a held pull request has lost the diffs an acceptance covers: its {@code flagged-changes.json} is gone or
     * is not the file the manifest records. Such a source has nothing to show, so it is answered as a changed file and
     * is never accepted: an acceptance would cover diffs nobody saw.
     */
    private boolean diffsLost(EntryId entryId, Source source) {
        return FlaggedChanges.heldBack(source) && flaggedChanges(entryId, source).isEmpty();
    }

    private Flagged shown(EntryId entryId, Source source) {
        return new Flagged(spans(source), flags(entryId, source), digest(source));
    }

    private Map<String, List<Span>> spans(Source source) {
        var spans = new HashMap<String, List<Span>>();
        for (var file : readable(source)) {
            ports.verdicts().decision(file.sha256()).map(Decision::spans).filter(flagged -> !flagged.isEmpty())
                    .ifPresent(flagged -> spans.put(file.path(), flagged));
        }
        return spans;
    }

    // ---------------------------------------------------------------- the stored source

    private Optional<Source> source(EntryId entryId, String sourceId) {
        Objects.requireNonNull(entryId, PARAM_ENTRY_ID);
        Objects.requireNonNull(sourceId, PARAM_SOURCE_ID);
        try (var lock = ports.locks().openTransaction()) {
            lock.acquire(workspace.lockKey());
            return manifest(lock, entryId).flatMap(manifest -> manifest.source(sourceId));
        }
    }

    private boolean edited(LockTransaction lock, EntryId entryId) {
        return ports.entries().verify(lock, entryId, ports.audit()) instanceof PendingEntryStore.Integrity.Tampered;
    }

    private Optional<SourceManifest> manifest(LockTransaction lock, EntryId entryId) {
        // The entry is verified after the read, so that a manifest edited before it is not answered as an absent one
        var manifest = ports.entries().verifiedSources(lock, entryId, ports.audit());
        if (edited(lock, entryId)) {
            throw new IllegalStateException("The pending entry %s does not verify".formatted(entryId));
        }
        return manifest;
    }

    private Optional<Source> unscreened(EntryId entryId, String sourceId) {
        return source(entryId, sourceId).filter(source -> source.verdict() == Verdict.UNSCREENED);
    }

    /** The files a model may read once the source is released: all but the diffs of a held pull request. */
    private static List<SourceFile> readable(Source source) {
        return source.files().stream().filter(file -> !FlaggedChanges.isFile(file)).toList();
    }

    /** The readable files with their content; empty if one is gone or is not what the manifest records. */
    private Optional<List<Text>> texts(EntryId entryId, Source source) {
        var texts = new ArrayList<Text>();
        for (var file : readable(source)) {
            var content = content(entryId, file);
            if (content.isEmpty()) {
                return Optional.empty();
            }
            texts.add(new Text(file, new String(content.get(), StandardCharsets.UTF_8)));
        }
        return Optional.of(texts);
    }

    private Optional<byte[]> content(EntryId entryId, SourceFile file) {
        var stored = StoreSnapshot.read(ports.entries().sourcesDirectory(entryId).resolve(file.path()), file.size(),
                file.sha256());
        return stored.integrity() == StoreIntegrity.VERIFIED ? stored.content() : Optional.empty();
    }

    private Optional<FlaggedChanges> flaggedChanges(EntryId entryId, Source source) {
        return FlaggedChanges.stored(ports.entries().sourcesDirectory(entryId), source);
    }

    private List<Flag> flags(EntryId entryId, Source source) {
        return flaggedChanges(entryId, source).map(FlaggedChanges::flags).orElse(List.of());
    }

    /** One digest over the files as the manifest lists them, so the audit record names exactly what was accepted. */
    private static String digest(Source source) {
        var listing = new StringBuilder();
        source.files().forEach(file -> listing.append(file.sha256()).append("  ").append(file.path()).append('\n'));
        return StoreDigest.of(listing.toString().getBytes(StandardCharsets.UTF_8)).sha256();
    }

    // ---------------------------------------------------------------- the batch and the transaction

    private SourceBatch.Item item(Source source, Text text, int number) {
        return SourceBatch.Item.builder().itemId("file-" + number).kind(batchKind(source)).source(author(source))
                .fields(Map.of("file", text.file().path())).text(ports.validation().enclose(text.content()))
                .sha256(text.file().sha256()).build();
    }

    private static String batchKind(Source source) {
        return switch (source.kind()) {
            case ISSUE -> "issue";
            case PR -> "pull_request";
            case LESSON -> "lesson";
            case DESCRIPTION, DOCUMENTS, LOCAL_CHANGES, EPIC_ROW -> throw new IllegalStateException(
                    "A source of the kind '%s' is never screened".formatted(source.kind().wireName()));
        };
    }

    private static String author(Source source) {
        if (source.kind() == SourceManifest.Kind.LESSON) {
            return LESSON_STORE;
        }
        // The authority and not the host: a name with an underscore is an authority, and no host to java.net.URI
        return Objects.requireNonNull(URI.create(source.reference()).getAuthority(), "the reference names its forge");
    }

    private long nextBatchNumber() {
        try (var lock = ports.locks().openTransaction()) {
            lock.acquire(workspace.lockKey());
            var transaction = ScopeTransaction.open(lock, workspace, ports.audit(), ports.clock());
            var number = IdentifierCounters.allocate(IdentifierCounters.Kind.BATCH_ID, transaction);
            transaction.commit();
            return number;
        }
    }

    /** One change of a source under the workspace lock; an empty result means that nothing was staged. */
    @FunctionalInterface
    private interface Change<T> {

        Optional<T> apply(ScopeTransaction transaction, SourceManifest manifest, Source source);
    }

    private <T> Optional<T> write(EntryId entryId, String sourceId, Change<T> change) {
        Objects.requireNonNull(entryId, PARAM_ENTRY_ID);
        Objects.requireNonNull(sourceId, PARAM_SOURCE_ID);
        try (var lock = ports.locks().openTransaction()) {
            lock.acquire(workspace.lockKey());
            var manifest = manifest(lock, entryId);
            var source = manifest.flatMap(found -> found.source(sourceId));
            if (source.isEmpty()) {
                return Optional.empty();
            }
            var transaction = ScopeTransaction.open(lock, workspace, ports.audit(), ports.clock());
            var result = change.apply(transaction, manifest.orElseThrow(), source.get());
            if (result.isPresent()) {
                transaction.commit();
            }
            return result;
        }
    }
}
