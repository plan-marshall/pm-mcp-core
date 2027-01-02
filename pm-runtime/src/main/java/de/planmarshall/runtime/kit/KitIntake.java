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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.config.SettingsConflict;
import de.planmarshall.runtime.credentials.CredentialAccount;
import de.planmarshall.runtime.credentials.SecretStoreException;
import de.planmarshall.runtime.kit.KitIntakePorts.Fetch;
import de.planmarshall.runtime.kit.KitIntakePorts.Subject;

/**
 * The kit's intake (PM-SKILL-6): the one way an item from outside the release enters the machine. Each method runs from
 * one act of the operator to the next wait or to an outcome:
 * <ul>
 * <li>{@link #add} and {@link #update} fetch the source at its pin, compute the digest of every file, run level 1, store
 * the files unscreened in {@code kit/intake/<intake_id>/}, run level 2 and, for a clean item, the labeller;</li>
 * <li>{@link #accept} takes a suspicious item on as untrusted and runs the labeller; {@link #reject} ends the intake;</li>
 * <li>{@link #confirm} writes the item, and is the only method that writes outside the intake area.</li>
 * </ul>
 * Every intake ends {@code recorded}, {@code refused} or {@code rejected}, and the last two leave the registry, the
 * machine skill directory and the credential store as they were. The model calls, the server connection, the git fetch,
 * the archive reader and the rule checker are ports ({@link KitIntakePorts}).
 *
 * @since 0.1
 */
public final class KitIntake {

    /** The source could not be fetched, or the server could not be connected. */
    public static final String SOURCE_UNREACHABLE = "source_unreachable";

    /** Level 1 refused the item; the report names the files, the rules and the refused lines. */
    public static final String LEVEL_ONE_REFUSED = "level_one_refused";

    /** The update names an item the registry does not hold. */
    public static final String ITEM_UNKNOWN = KitStoreRefusal.Reason.ITEM_UNKNOWN.wire();

    /** The request states nothing that differs from what is recorded and installed. */
    public static final String PIN_UNCHANGED = "pin_unchanged";

    /** The files of an item that passed level 1 could not be stored in the intake area. */
    public static final String INTAKE_AREA_UNWRITABLE = "intake_area_unwritable";

    /** Why an update of an item the operator accepted as untrusted goes to the operator's wait again. */
    public static final String RECORDED_UNTRUSTED = "recorded_untrusted";

    private static final Pattern ITEM_ID = Pattern.compile(ProjectKit.ITEM_ID_PATTERN);
    private static final String PLACEHOLDER_PIN = "0".repeat(64);
    private static final int STATUS_WRITE_ATTEMPTS = 3;
    private static final KitLevelOneReport NO_FINDINGS = new KitLevelOneReport(List.of());

    private final KitIntakePorts ports;
    private final KitLevelOne levelOne;
    private final KitIntakeRecorder recorder;

    /**
     * @param ports the stores, the fetchers and the ports of the intake
     */
    public KitIntake(KitIntakePorts ports) {
        this.ports = Objects.requireNonNull(ports, "ports");
        this.levelOne = new KitLevelOne(ports.rules(), ports.toolBounds());
        this.recorder = new KitIntakeRecorder(ports);
    }

    /** What a fetch brought. */
    private sealed interface Content {

        record Skill(KitLevelOne.SkillFiles files) implements Content {
        }

        record Server(List<KitTool> tools) implements Content {
        }

        record Failed(String detail) implements Content {
        }
    }

    /**
     * Runs the intake of an item the operator adds. A server that is registered already is added again: its tool list is
     * fetched anew, and the tools it no longer offers are dropped with the confirmation. A refused registered skill or
     * server reaches the confirmation again, which makes it `active`.
     *
     * @param request the item's name, its source and its pin
     * @return the outcome {@code refused}, or the operator's wait
     */
    public KitIntakeStep add(KitIntakeRequest request) {
        Objects.requireNonNull(request, "request");
        var recorded = ports.registry().read().registered().get(request.itemId());
        var again = recorded != null && recorded.kind() == request.kind()
                && (recorded.kind() == KitItemKind.SERVER || !recorded.status().usable());
        return run(request, again ? recorded : null);
    }

    /**
     * Runs the intake of a registered item at a new pin, on the changed files only, and shows the change as a diff
     * against the recorded digests. The recorded pin stays in use until the confirmation.
     *
     * @param request the registered item's name and its source at the new pin
     * @return the outcome {@code refused}, or the operator's wait
     */
    public KitIntakeStep update(KitIntakeRequest request) {
        Objects.requireNonNull(request, "request");
        var recorded = ports.registry().read().registered().get(request.itemId());
        if (recorded == null) {
            return refused(ITEM_UNKNOWN, "no such item: '%s'".formatted(request.itemId()));
        }
        return run(request, recorded);
    }

    /**
     * Takes a suspicious item on as untrusted and runs the labeller. The item stays marked untrusted for as long as it
     * is registered.
     *
     * @param step   the operator's wait on the suspicious item
     * @param reason why the operator accepts the item
     * @return the operator's wait on the confirmation
     * @throws KitRefusal if the reason is blank
     */
    public KitIntakeStep accept(KitIntakeStep.Suspicious step, String reason) {
        Objects.requireNonNull(step, "step");
        if (Objects.requireNonNull(reason, "reason").isBlank()) {
            throw KitRefusal.item("an item is accepted as untrusted with a reason");
        }
        return label(step.intake().toBuilder().acceptedReason(reason).build());
    }

    /**
     * Ends an intake on the operator's rejection, at the screening or at the confirmation. Nothing was written, and the
     * intake area is deleted.
     *
     * @param intake the intake
     * @return the outcome {@code rejected}
     */
    public KitIntakeStep reject(KitIntakeCase intake) {
        Objects.requireNonNull(intake, "intake");
        KitIntakeRecorder.tidy(KitIntakeRecorder.area(ports.base(), intake.intakeId()));
        return new KitIntakeStep.Rejected(intake.intakeId());
    }

    /**
     * Records the item on the operator's confirmation: the only write of an intake outside its area.
     *
     * @param step         the operator's wait on the confirmation
     * @param confirmation the labels and {@code provides} as edited, and the revisions the operator saw
     * @return the outcome {@code recorded}, or the same wait with the refusal of this confirmation
     */
    public KitIntakeStep confirm(KitIntakeStep.Proposed step, KitConfirmation confirmation) {
        Objects.requireNonNull(step, "step");
        Objects.requireNonNull(confirmation, "confirmation");
        return recorder.confirmed(step.intake(), confirmation);
    }

    /**
     * Runs level 1 on a directory that is not registered, {@code kit check <directory>}, with the report an intake gives.
     * It writes nothing.
     *
     * @param directory the directory of a skill
     * @return the findings of level 1
     */
    public KitLevelOneReport check(Path directory) {
        Objects.requireNonNull(directory, "directory");
        var name = String.valueOf(directory.getFileName());
        try {
            return levelOne.check(name, KitLevelOne.read(directory)).report();
        } catch (IOException | UncheckedIOException _) {
            return new KitLevelOneReport(List.of(new KitLevelOneReport.Finding(name,
                    KitLevelOneReport.FILE_UNREADABLE, "directory", null)));
        }
    }

    /**
     * Looks every registered item's releases up, {@code kit check}: at the release URL the registry records for it, and
     * at no address that is derived. An item recorded with no release URL is not looked up and reads
     * {@code no_release_source} in the report; a newer release without a pin is reported only, and a pin on another
     * host or no HTTPS address is {@code malformed_response} and writes nothing. A newer release whose answer carries
     * a valid pin records the item's status {@code update_available} with that pin through
     * {@link KitRegistryStore#changeStatus}, re-reading the registry for a bounded number of attempts where it moved
     * meanwhile and writing only while the entry is the same active item of the source that was looked up; no other
     * status is written and no update is applied.
     *
     * @return the report of the check
     */
    public KitCheckReport check() {
        var registry = ports.registry().read();
        var results = new HashMap<String, ReleaseLookup.Result>();
        var lookedUp = new HashMap<String, KitItemRecord>();
        registry.registered().forEach((id, item) -> item.source().releaseUrlValue().ifPresent(url -> {
            var result = ports.releases().lookup(new ReleaseLookup.Request(url, item.recordedAt(),
                    URI.create(item.source().location())));
            results.put(id, result);
            lookedUp.put(id, item);
            if (result instanceof ReleaseLookup.Result.Newer(_, _, var pin) && pin != null) {
                recordUpdate(id, item.kind(), item.source(), item.recordedAt(), pin);
            }
        }));
        var current = ports.registry().read();
        results.keySet().removeIf(id -> {
            var before = lookedUp.get(id);
            var now = current.registered().get(id);
            return before == null || now == null || now.kind() != before.kind()
                    || !now.source().equals(before.source()) || !now.recordedAt().equals(before.recordedAt());
        });
        return KitCheckReport.of(current, results, ports.clock().instant());
    }

    /** Records {@code update_available} with the pin for the source the lookup asked, over a few attempts. */
    private void recordUpdate(String id, KitItemKind kind, KitSource lookedUp, Instant recordedAt,
            ReleaseLookup.Pin pin) {
        for (var attempt = 0; attempt < STATUS_WRITE_ATTEMPTS; attempt++) {
            var registry = ports.registry().read();
            var current = registry.registered().get(id);
            if (current == null || current.kind() != kind || !current.source().equals(lookedUp)
                    || !current.recordedAt().equals(recordedAt)
                    || current.status().state() != KitStatus.State.ACTIVE
                    || current.source().pin().equals(pin.sha256())) {
                return;
            }
            var newSource = new KitSource(current.source().kind(), pin.url().toString(), current.source().subpath(),
                    pin.sha256(), current.source().releaseUrl());
            var status = KitStatus.updateAvailable(newSource);
            try {
                ports.registry().changeStatus(id, status, registry.revision());
                return;
            } catch (SettingsConflict | KitRefusal _) {
                // another writer moved or replaced the entry meanwhile: read it as it stands again
            }
        }
    }

    private KitIntakeStep run(KitIntakeRequest request, @Nullable KitItemRecord recorded) {
        var early = statedSource(request);
        if (early.isPresent()) {
            return early.get();
        }
        if (recorded != null && recorded.source().kind() != request.sourceKind()) {
            return refused(KitRefusal.Reason.SOURCE_INVALID.wire(),
                    "an update keeps the kind of the recorded source");
        }
        if (recorded != null && !recorded.origin().equals(request.origin())) {
            return refused(KitRefusal.Reason.SOURCE_INVALID.wire(), "an update keeps the recorded origin");
        }
        var intakeId = ports.intakeIds().get();
        var area = KitIntakeRecorder.area(ports.base(), intakeId);
        var waiting = false;
        try {
            var step = attempt(request, recorded, intakeId, area);
            waiting = !(step instanceof KitIntakeStep.Refused);
            return step;
        } finally {
            if (!waiting) {
                KitIntakeRecorder.tidy(area);
            }
        }
    }

    private KitIntakeStep attempt(KitIntakeRequest request, @Nullable KitItemRecord recorded, String intakeId,
            Path area) {
        try {
            return digest(request, recorded, intakeId, area);
        } catch (IOException | UncheckedIOException e) {
            return refused(SOURCE_UNREACHABLE, "the source could not be read: " + e.getClass().getSimpleName());
        } catch (KitRefusal refusal) {
            return refused(refusal.reason().wire(), refusal.getMessage());
        }
    }

    /** The refusals of a request before anything is fetched: a name or a source outside its form, a missing pin. */
    private static Optional<KitIntakeStep> statedSource(KitIntakeRequest request) {
        var id = request.itemId();
        var server = request.kind() == KitItemKind.SERVER;
        if (!ITEM_ID.matcher(id).matches() || server && !KitGrammar.SERVER_ID.matcher(id).matches()) {
            return Optional.of(refused(KitRefusal.Reason.ITEM_INVALID.wire(), "the id is outside its grammar"));
        }
        if (!request.sourceKind().serves(request.kind())) {
            return Optional.of(refused(KitRefusal.Reason.SOURCE_INVALID.wire(),
                    "the source's kind is none of the item's kind"));
        }
        try {
            source(request, pinnedByContent(request) && request.pin() == null ? PLACEHOLDER_PIN : request.pin());
            return Optional.empty();
        } catch (KitRefusal refusal) {
            return Optional.of(refused(refusal.reason().wire(), refusal.getMessage()));
        }
    }

    private KitIntakeStep digest(KitIntakeRequest request, @Nullable KitItemRecord recorded, String intakeId,
            Path area) throws IOException {
        var content = fetch(request, recorded, area);
        if (content instanceof Content.Failed(var detail)) {
            return refused(SOURCE_UNREACHABLE, detail);
        }
        var checked = content instanceof Content.Skill(var files) ? levelOne.check(request.itemId(), files)
                : levelOne.checkTools(request.itemId(), tools(content));
        if (checked.report().refused()) {
            return new KitIntakeStep.Refused(LEVEL_ONE_REFUSED, "level 1 refuses %d file(s) or tool(s)"
                    .formatted(checked.report().files().size()), checked.report());
        }
        var digests = content instanceof Content.Skill(var files) ? files.digests() : toolListDigest(checked);
        var pin = pinnedByContent(request) ? contentPin(request, digests) : request.pin();
        if (request.pin() != null && !request.pin().equals(pin)) {
            return refused(KitRefusal.Reason.PIN_INVALID.wire(), "the content is not the one the pin names");
        }
        var source = source(request, pin);
        if (recorded != null && recorded.status().usable() && recorded.digests().equals(digests)
                && statesNothingNew(request, source, recorded) && installed(recorded)) {
            return refused(PIN_UNCHANGED, "the source is at the recorded pin, and the request states nothing new");
        }
        if (!storedUnscreened(area, content)) {
            return refused(INTAKE_AREA_UNWRITABLE, "the intake area could not be written");
        }
        var screening = screening(request, checked, recorded);
        var dropped = droppedTools(recorded, tools(content));
        var intake = KitIntakeCase.builder().intakeId(intakeId).request(request).source(source).digests(digests)
                .tools(tools(content)).parts(checked.cleaned()).description(checked.description())
                .authorLabels(checked.authorLabels()).proposalProblems(List.of()).screening(screening)
                .recorded(recorded).update(recorded == null || recorded.source().pin().equals(source.pin()) ? null
                : KitUpdate.of(recorded, source, digests)).droppedTools(dropped)
                .droppedFrom(dropped.isEmpty() ? List.of() : ports.users().usersOf(request.itemId())).build();
        return screening.suspicious() ? new KitIntakeStep.Suspicious(intake) : label(intake);
    }

    private KitScreening screening(KitIntakeRequest request, KitLevelOne.Checked checked,
            @Nullable KitItemRecord recorded) {
        var subject = new Subject(request.itemId(), checked.description(), checked.cleaned());
        return KitScreenings.screen(ports, subject, changed(subject, recorded), request.kind() == KitItemKind.SKILL,
                recorded != null && recorded.verdicts().untrusted() ? RECORDED_UNTRUSTED : null);
    }

    private static List<KitTool> tools(Content content) {
        return content instanceof Content.Server(var fetched) ? fetched : List.of();
    }

    private KitIntakeStep label(KitIntakeCase intake) {
        var ground = KitLabelling.Ground.of(ports.vocabulary().read().vocabulary(), ports.ecosystems().get(),
                ports.registry().read());
        var proposal = ports.labeller().propose(
                new Subject(intake.request().itemId(), intake.description(), intake.parts()), ground.schema());
        var problems = proposal.map(proposed -> KitLabelling.problems(proposed, ground)).orElse(List.of());
        return new KitIntakeStep.Proposed(intake.toBuilder()
                .proposal(problems.isEmpty() ? proposal.orElse(null) : null).proposalProblems(problems).build(), null);
    }

    /**
     * Whether the request states what is recorded: the source with every member, among them the location and the release
     * URL, the licence, and no credential, because a stated credential is never compared with the stored one. A licence
     * the request leaves out is the recorded one.
     */
    private static boolean statesNothingNew(KitIntakeRequest request, KitSource source, KitItemRecord recorded) {
        return recorded.source().equals(source) && request.credential() == null
                && (request.licence() == null || request.licence().equals(recorded.licence()));
    }

    /**
     * Whether the files of a recorded skill are the recorded ones. Where a confirmation was interrupted they are not, and
     * an update at the recorded pin installs them again.
     */
    private boolean installed(KitItemRecord recorded) {
        if (recorded.kind() != KitItemKind.SKILL) {
            return true;
        }
        try {
            return KitLevelOne.read(KitIntakeRecorder.skillDirectory(ports.base(), recorded.id())).digests()
                    .equals(recorded.digests());
        } catch (IOException | UncheckedIOException _) {
            return false;
        }
    }

    private Content fetch(KitIntakeRequest request, @Nullable KitItemRecord recorded, Path area)
            throws IOException {
        return switch (request.sourceKind()) {
            case DIRECTORY -> skill(Path.of(request.location()), null);
            case CHECKOUT -> skill(Path.of(request.location()), request.subpath());
            case GIT -> git(request, area);
            case ARCHIVE, RELEASE_ASSET -> archive(request, area);
            case REMOTE, TEMPLATE -> server(request, recorded);
        };
    }

    /**
     * The tools are fetched as the proxy will call them: with the credential the request states, or with the stored one
     * of a recorded server at the same destination.
     */
    private Content server(KitIntakeRequest request, @Nullable KitItemRecord recorded) {
        @Nullable String secret;
        try {
            secret = request.credential() != null ? request.credential()
                    : storedCredential(request, recorded).orElse(null);
        } catch (SecretStoreException e) {
            return new Content.Failed("the credential store failed: " + e.reason().code());
        }
        return switch (ports.connector().tools(request.sourceKind(), request.location(), secret)) {
            case Fetch.Done<List<KitTool>>(var tools) -> new Content.Server(List.copyOf(tools));
            case Fetch.Failed<List<KitTool>>(var detail) -> new Content.Failed(detail);
        };
    }

    private Optional<String> storedCredential(KitIntakeRequest request, @Nullable KitItemRecord recorded) {
        if (recorded == null || recorded.server() == null || !recorded.server().authenticated()
                || !KitIntakeRecorder.sameDestination(recorded, source(request, recorded.source().pin()))) {
            return Optional.empty();
        }
        return recorded.ownedCredentialKey().flatMap(key -> ports.secrets().get(CredentialAccount.global(key)));
    }

    /** Reads a skill in place, from its directory inside a root it may not leave. */
    private static Content skill(Path root, @Nullable String subpath) throws IOException {
        var directory = subpath == null ? root : root.resolve(subpath);
        if (!Files.isDirectory(directory)) {
            return new Content.Failed("the source holds no such directory");
        }
        if (!directory.toRealPath().startsWith(root.toRealPath())) {
            return new Content.Failed("the item's directory lies outside its source");
        }
        return new Content.Skill(KitLevelOne.read(directory));
    }

    /** The git fetch is a port; the credential of the repository's host is read here, by the origin rule. */
    private Content git(KitIntakeRequest request, Path area) throws IOException {
        var repository = request.location();
        var origin = URI.create("https://" + repository.substring(0, repository.indexOf('/')) + "/");
        @Nullable String secret;
        switch (ports.credentials().credentialFor(origin)) {
            case SourceCredential.Lookup.StoreFailed(var reason) -> {
                return new Content.Failed("the credential store failed: " + reason.code());
            }
            case SourceCredential.Lookup.Found(var found) -> secret = found;
            case SourceCredential.Lookup.None _ -> secret = null;
        }
        return switch (ports.git().fetch(repository, Objects.requireNonNull(request.pin()), secret,
                area.resolve("source"))) {
            case Fetch.Done<Path>(var tree) -> skill(tree, request.subpath());
            case Fetch.Failed<Path>(var detail) -> new Content.Failed(detail);
        };
    }

    private Content archive(KitIntakeRequest request, Path area) throws IOException {
        var remote = new ArchiveFetcher.Source.Remote(URI.create(request.location()),
                Objects.requireNonNull(request.pin()), ports.limits());
        return switch (ports.archives().fetch(remote, area)) {
            case ArchiveFetcher.Result.Refused(var refusal, var detail) ->
                new Content.Failed(refusal.code() + ": " + detail);
            case ArchiveFetcher.Result.Fetched(var file) when request.sourceKind() == KitSourceKind.RELEASE_ASSET ->
                new Content.Skill(KitLevelOne.single(file));
            case ArchiveFetcher.Result.Fetched(var file) -> switch (ports.unpacker().unpack(file,
                    area.resolve("source"))) {
                case Fetch.Done<Path>(var tree) -> skill(tree, request.subpath());
                case Fetch.Failed<Path>(var detail) -> new Content.Failed(detail);
            };
        };
    }

    /** Empties the area of what the fetch left there, and stores a skill's files as unscreened. */
    private static boolean storedUnscreened(Path area, Content content) {
        try {
            KitIntakeRecorder.delete(area);
            if (content instanceof Content.Skill(var files)) {
                var unscreened = area.resolve(KitIntakeRecorder.UNSCREENED);
                Files.createDirectories(unscreened);
                for (var file : files.files().entrySet()) {
                    Files.write(unscreened.resolve(file.getKey()), file.getValue());
                }
            }
            return true;
        } catch (IOException | UncheckedIOException _) {
            return false;
        }
    }

    /** The parts an intake screens: all of a new item, and of a recorded one those whose text is not the recorded one. */
    private static Set<String> changed(Subject subject, @Nullable KitItemRecord recorded) {
        var names = new LinkedHashSet<>(subject.parts().keySet());
        if (recorded != null) {
            var known = recorded.server() == null ? recorded.digests() : toolDigests(recorded.server().tools());
            names.removeIf(name -> KitVerdictCache.digest(subject.parts().get(name)).equals(known.get(name)));
        }
        return names;
    }

    private static List<String> droppedTools(@Nullable KitItemRecord recorded, List<KitTool> offered) {
        if (recorded == null || recorded.server() == null) {
            return List.of();
        }
        var names = offered.stream().map(KitTool::name).toList();
        return recorded.server().tools().stream().map(KitTool::name).filter(name -> !names.contains(name)).toList();
    }

    private static Map<String, String> toolDigests(List<KitTool> tools) {
        var digests = new TreeMap<String, String>();
        tools.forEach(tool -> digests.put(tool.name(), KitVerdictCache.digest(KitLevelOne.toolText(tool))));
        return digests;
    }

    static Map<String, String> toolListDigest(KitLevelOne.Checked checked) {
        var digests = new TreeMap<String, String>();
        checked.cleaned().forEach((tool, text) -> digests.put(tool, KitVerdictCache.digest(text)));
        return Map.of(KitDigests.TOOL_LIST, KitDigests.treeDigest(digests));
    }

    private static boolean pinnedByContent(KitIntakeRequest request) {
        return request.sourceKind() == KitSourceKind.DIRECTORY || request.sourceKind() == KitSourceKind.REMOTE;
    }

    private static String contentPin(KitIntakeRequest request, Map<String, String> digests) {
        return request.sourceKind() == KitSourceKind.DIRECTORY ? KitDigests.treeDigest(digests)
                : digests.get(KitDigests.TOOL_LIST);
    }

    private static KitSource source(KitIntakeRequest request, @Nullable String pin) {
        return new KitSource(request.sourceKind(), request.location(), request.subpath(), pin,
                request.releaseUrl());
    }

    private static KitIntakeStep refused(String reason, String detail) {
        return new KitIntakeStep.Refused(reason, detail, NO_FINDINGS);
    }
}
