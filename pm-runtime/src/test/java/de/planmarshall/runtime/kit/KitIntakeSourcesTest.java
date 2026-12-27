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

import static de.planmarshall.runtime.kit.KitIntakeFixture.directoryRequest;
import static de.planmarshall.runtime.kit.KitIntakeFixture.skillFiles;
import static de.planmarshall.runtime.kit.KitIntakeFixture.write;
import static de.planmarshall.runtime.kit.KitItemFixtures.commit;
import static de.planmarshall.runtime.kit.KitItemFixtures.digest;
import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.repository;
import static de.planmarshall.runtime.kit.KitItemFixtures.word;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArgument;
import static org.easymock.EasyMock.isNull;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.mockwebserver.EnableMockWebServer;
import de.cuioss.test.mockwebserver.URIBuilder;
import de.cuioss.test.mockwebserver.dispatcher.HttpMethodMapper;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcher;
import de.cuioss.test.mockwebserver.dispatcher.ModuleDispatcherElement;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import javax.net.ssl.SSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.routing.Routing;
import de.planmarshall.runtime.credentials.CredentialAccount;
import de.planmarshall.runtime.kit.KitIntakePorts.Fetch;
import de.planmarshall.runtime.kit.KitIntakePorts.SkillRules;

/**
 * The fetch, the digests, level 1 and the unscreened storage of the kit's intake (Kits § Intake, steps 1 to 3), once per
 * kind of source: the item reaches the operator's wait with its files in the intake area only, and a failed fetch or a
 * refusal of level 1 leaves the registry and the skill directory unchanged.
 */
@EnableMockWebServer(useHttps = true)
@EnableGeneratorController
@ModuleDispatcher
@DisplayName("Kit intake: fetch, digests, level 1 and the unscreened storage")
class KitIntakeSourcesTest {

    private final Routing routing = new Routing();
    private URI root;
    private KitIntakeFixture fixture;
    private final String itemId = id("sk");
    private final Map<String, String> files = skillFiles();

    @TempDir
    Path base;

    @TempDir
    Path outside;

    ModuleDispatcherElement getModuleDispatcher() {
        return routing.dispatcher("/", HttpMethodMapper.GET);
    }

    @BeforeEach
    void start(URIBuilder uriBuilder, SSLContext sslContext) {
        root = uriBuilder.build().resolve("/");
        fixture = new KitIntakeFixture(base);
        fixture.archives = new ArchiveFetcher(SourceCredential.none(), sslContext);
        fixture.rulesAccept().screenerClean().labellerSilent();
    }

    private Map<String, String> digests() {
        var digests = new TreeMap<String, String>();
        files.forEach((name, text) -> digests.put(name, KitVerdictCache.digest(text)));
        return digests;
    }

    private KitIntakeRequest request(KitSourceKind kind, String location) {
        return KitIntakeRequest.builder().itemId(itemId).kind(KitItemKind.SKILL).origin(KitOrigin.MACHINE)
                .sourceKind(kind).location(location).build();
    }

    private KitIntakeCase proposed(KitIntakeStep step) {
        return assertInstanceOf(KitIntakeStep.Proposed.class, step, "the item should reach the confirmation")
                .intake();
    }

    private KitIntakeStep.Refused refused(KitIntakeStep step) {
        return assertInstanceOf(KitIntakeStep.Refused.class, step, "the intake should end as refused");
    }

    private void assertStoredUnscreened(KitIntakeCase intake, String pin) {
        assertAll(
                () -> assertEquals(digests(), intake.digests(), "every file has its SHA-256 digest"),
                () -> assertEquals(pin, intake.source().pin(), "the source carries its pin"),
                () -> assertEquals(fixture.description, intake.description(), "the declared purpose is read"),
                () -> assertEquals(fixture.authorLabels, intake.authorLabels(), "the author's labels are shown"),
                () -> assertEquals(files.get(KitDigests.SKILL_FILE), Files.readString(
                                fixture.area().resolve("unscreened").resolve(KitDigests.SKILL_FILE)),
                        "the file lies unscreened in the area"),
                () -> fixture.assertOnlyTheAreaWritten(itemId));
    }

    @Test
    @DisplayName("a directory is read in place and pinned by the tree digest of its files")
    void directory() {
        var directory = write(outside.resolve(word()), files);

        var intake = proposed(fixture.start().add(directoryRequest(itemId, directory)));

        assertStoredUnscreened(intake, KitDigests.treeDigest(digests()));
        assertTrue(routing.requests().isEmpty(), "a directory is read without a request");
    }

    @Test
    @DisplayName("a checkout is read in place below its subpath and pinned by the stated commit")
    void checkout() {
        var subpath = "skills/" + word();
        write(outside.resolve(subpath), files);
        var commit = commit();

        var intake = proposed(fixture.start().add(request(KitSourceKind.CHECKOUT, outside.toString())
                .toBuilder().subpath(subpath).pin(commit).build()));

        assertStoredUnscreened(intake, commit);
        assertTrue(routing.requests().isEmpty(), "a checkout is read without a request");
    }

    @Test
    @DisplayName("a git source is fetched through the port at its commit, with no credential where none is stored")
    void git() {
        var repository = repository();
        var commit = commit();
        var subpath = "skills/" + word();
        expect(fixture.git.fetch(eq(repository), eq(commit), isNull(), anyObject())).andAnswer(() -> {
            Path destination = getCurrentArgument(3);
            write(destination.resolve(subpath), files);
            return new Fetch.Done<>(destination);
        });

        var intake = proposed(fixture.start().add(request(KitSourceKind.GIT, repository).toBuilder().subpath(subpath)
                .pin(commit).build()));

        assertStoredUnscreened(intake, commit);
        fixture.verifyPorts();
    }

    @Test
    @DisplayName("a git source of a host with a credential entry is fetched with that credential")
    void gitWithCredential() {
        var repository = repository();
        var commit = commit();
        var secret = word() + word();
        var account = CredentialAccount.global(word());
        var host = URI.create("https://" + repository.substring(0, repository.indexOf('/')) + "/");
        fixture.storedCredentials.put(account, secret);
        fixture.credentials = new SourceCredential(fixture.secrets,
                List.of(new SourceCredential.Entry(host, account)));
        expect(fixture.git.fetch(eq(repository), eq(commit), eq(secret), anyObject())).andAnswer(() -> {
            Path destination = getCurrentArgument(3);
            return new Fetch.Done<>(write(destination, files));
        });

        var intake = proposed(fixture.start().add(request(KitSourceKind.GIT, repository).toBuilder()
                .pin(commit).build()));

        assertStoredUnscreened(intake, commit);
        fixture.verifyPorts();
    }

    @Test
    @DisplayName("a credential store that fails ends the intake unreachable, with no call of the git port")
    void gitCredentialStoreFails() {
        var repository = repository();
        var account = CredentialAccount.global(word());
        var host = URI.create("https://" + repository.substring(0, repository.indexOf('/')) + "/");
        fixture.credentialStoreLocked = true;
        fixture.credentials = new SourceCredential(fixture.secrets,
                List.of(new SourceCredential.Entry(host, account)));

        var refusal = refused(fixture.start().add(request(KitSourceKind.GIT, repository).toBuilder().pin(commit())
                .build()));

        assertEquals(KitIntake.SOURCE_UNREACHABLE, refusal.reason(), "a failing store is no missing entry");
        fixture.assertNothingWritten(itemId);
        fixture.verifyPorts();
    }

    @Test
    @DisplayName("an archive is downloaded against its SHA-256 and unpacked through the port")
    void archive() {
        var archive = word().getBytes(UTF_8);
        var pin = KitVerdictCache.digest(archive);
        var path = "/" + word() + ".zip";
        routing.on("GET", path, Routing.response(200, new String(archive, UTF_8), Map.of()));
        expect(fixture.unpacker.unpack(anyObject(), anyObject())).andAnswer(() -> {
            Path destination = getCurrentArgument(1);
            return new Fetch.Done<>(write(destination, files));
        });

        var intake = proposed(fixture.start().add(request(KitSourceKind.ARCHIVE, root.resolve(path).toString())
                .toBuilder().pin(pin).releaseUrl(KitReleaseUrl.none()).build()));

        assertStoredUnscreened(intake, pin);
        fixture.verifyPorts();
    }

    @Test
    @DisplayName("a release asset is the SKILL.md of a skill with no other file")
    void releaseAsset() {
        var text = files.get(KitDigests.SKILL_FILE);
        var pin = KitVerdictCache.digest(text);
        var path = "/" + word() + "/SKILL.md";
        routing.on("GET", path, Routing.response(200, text, Map.of()));
        var releaseUrl = KitReleaseUrl.of(root.resolve("/" + word()));

        var intake = fixture.start();
        var waiting = assertInstanceOf(KitIntakeStep.Proposed.class, intake.add(request(
                        KitSourceKind.RELEASE_ASSET, root.resolve(path).toString()).toBuilder().pin(pin)
                        .releaseUrl(releaseUrl).build()),
                "the asset should reach the confirmation");
        var onlyTheArea = registryAndSkillsUntouched();
        intake.confirm(waiting, fixture.confirmation(KitItemFixtures.QUARKUS_LABELS, "standards:" + word()));

        assertAll(
                () -> assertEquals(Map.of(KitDigests.SKILL_FILE, pin), waiting.intake().digests(),
                        "the asset's digest is its pin"),
                () -> assertTrue(onlyTheArea, "nothing is recorded before the confirmation"),
                () -> assertEquals(releaseUrl, fixture.registry.read().registered().get(itemId).source()
                        .releaseUrl(), "the registry records the release URL"));
    }

    @Test
    @DisplayName("a corrected release URL of a recorded asset is recorded; the same one again is pin_unchanged")
    void correctedReleaseUrl() {
        var text = files.get(KitDigests.SKILL_FILE);
        var path = "/" + word() + "/SKILL.md";
        // The asset is fetched once per request, so the route answers every time.
        routing.on("GET", path, _ -> Routing.response(200, text, Map.of()));
        var asset = request(KitSourceKind.RELEASE_ASSET, root.resolve(path).toString())
                .toBuilder().pin(KitVerdictCache.digest(text)).releaseUrl(KitReleaseUrl.none()).build();
        var corrected = asset.toBuilder().releaseUrl(KitReleaseUrl.of(root.resolve("/" + word()))).build();
        var provides = "standards:" + word();
        var intake = fixture.start();
        assertInstanceOf(KitIntakeStep.Recorded.class, intake.confirm(new KitIntakeStep.Proposed(
                        proposed(intake.add(asset)), null), fixture.confirmation(KitItemFixtures.QUARKUS_LABELS, provides)),
                "the asset should be recorded first");

        var same = refused(intake.update(asset));
        var step = intake.confirm(assertInstanceOf(KitIntakeStep.Proposed.class, intake.update(corrected),
                "the corrected address should reach the confirmation"),
                fixture.confirmation(KitItemFixtures.QUARKUS_LABELS, provides));

        assertAll("the asset at its recorded pin",
                () -> assertEquals(KitIntake.PIN_UNCHANGED, same.reason(), "the same statement is refused"),
                () -> assertInstanceOf(KitIntakeStep.Recorded.class, step, "the correction is recorded"),
                () -> assertEquals(corrected.releaseUrl(), fixture.registry.read().registered().get(itemId)
                        .source().releaseUrl(), "the registry holds the corrected address"));
    }

    private boolean registryAndSkillsUntouched() {
        return fixture.registry.read().registered().isEmpty() && !Files.exists(fixture.skillDirectory(itemId));
    }

    @Test
    @DisplayName("an archive or release asset stated with neither a release URL nor 'none' is refused unfetched")
    void releaseUrlMissing() {
        var intake = fixture.start();

        var archive = refused(intake.add(request(KitSourceKind.ARCHIVE, root.resolve("/" + word() + ".zip").toString())
                .toBuilder().pin(digest()).build()));
        var asset = refused(intake.add(request(KitSourceKind.RELEASE_ASSET,
                root.resolve("/SKILL.md").toString()).toBuilder().pin(digest()).build()));

        // The reason code is the contract of the registry's source rule.
        assertAll(
                () -> assertEquals("release_url_missing", archive.reason(), "an archive states its release URL"),
                () -> assertEquals("release_url_missing", asset.reason(), "an asset states its release URL"),
                () -> assertTrue(routing.requests().isEmpty(), "nothing is fetched before the refusal"),
                () -> fixture.assertNothingWritten(itemId));
    }

    @Test
    @DisplayName("a failed download ends as source_unreachable and writes nothing")
    void archiveUnreachable() {
        var path = "/" + word() + ".zip";
        routing.on("GET", path, Routing.response(404, "", Map.of()));

        var refusal = refused(fixture.start().add(request(KitSourceKind.ARCHIVE, root.resolve(path).toString())
                .toBuilder().pin(digest()).releaseUrl(KitReleaseUrl.none()).build()));

        assertEquals(KitIntake.SOURCE_UNREACHABLE, refusal.reason(), "a failed download is unreachable");
        fixture.assertNothingWritten(itemId);
    }

    @Test
    @DisplayName("an archive the reader cannot unpack ends as source_unreachable and leaves no download behind")
    void archiveUnreadable() {
        var archive = word().getBytes(UTF_8);
        var path = "/" + word() + ".zip";
        var detail = word();
        routing.on("GET", path, Routing.response(200, new String(archive, UTF_8), Map.of()));
        expect(fixture.unpacker.unpack(anyObject(), anyObject())).andReturn(new Fetch.Failed<>(detail));

        var refusal = refused(fixture.start().add(request(KitSourceKind.ARCHIVE, root.resolve(path).toString())
                .toBuilder().pin(KitVerdictCache.digest(archive)).releaseUrl(KitReleaseUrl.none()).build()));

        assertAll(
                () -> assertEquals(KitIntake.SOURCE_UNREACHABLE, refusal.reason(),
                        "an unreadable archive is unreachable"),
                () -> assertEquals(detail, refusal.detail(), "the reader's detail is passed on"),
                () -> fixture.assertNothingWritten(itemId));
    }

    @Test
    @DisplayName("a failed git fetch ends as source_unreachable and writes nothing")
    void gitUnreachable() {
        expect(fixture.git.fetch(anyObject(), anyObject(), isNull(), anyObject()))
                .andReturn(new Fetch.Failed<>(word()));

        var refusal = refused(fixture.start().add(request(KitSourceKind.GIT, repository()).toBuilder().pin(commit())
                .build()));

        assertEquals(KitIntake.SOURCE_UNREACHABLE, refusal.reason(), "a failed git fetch is unreachable");
        fixture.assertNothingWritten(itemId);
    }

    @Test
    @DisplayName("a directory that does not exist is unreachable; a subpath that leaves it is source_invalid")
    void directoryUnreachable() {
        var checkout = write(outside.resolve(id("co")), files);
        var elsewhere = write(outside.resolve(id("el")), files);
        var intake = fixture.start();

        var missing = refused(intake.add(directoryRequest(itemId, outside.resolve(word()))));
        var escaping = refused(intake.add(request(KitSourceKind.CHECKOUT,
                checkout.toString()).toBuilder().subpath("../" + elsewhere.getFileName()).pin(commit()).build()));

        assertAll(
                () -> assertEquals(KitIntake.SOURCE_UNREACHABLE, missing.reason(),
                        "a missing directory is unreachable"),
                () -> assertEquals("source_invalid", escaping.reason(),
                        "a subpath outside the checkout is refused"),
                () -> fixture.assertNothingWritten(itemId));
    }

    @Test
    @DisplayName("a directory stated with a pin that is not its tree digest is refused (reason pin_invalid)")
    void directoryPinMismatch() {
        var directory = write(outside.resolve(word()), files);

        var refusal = refused(fixture.start().add(directoryRequest(itemId, directory).toBuilder().pin(digest())
                .build()));

        assertEquals("pin_invalid", refusal.reason(), "the stated pin is checked against the content");
        fixture.assertNothingWritten(itemId);
    }

    @Test
    @DisplayName("an id outside the grammar and a source of another kind of item are refused before a fetch")
    void requestOutsideItsForm() {
        var directory = write(outside.resolve(word()), files);
        var intake = fixture.start();

        var name = refused(intake.add(directoryRequest("Not_An_Id", directory)));
        var kind = refused(intake.add(request(KitSourceKind.REMOTE, root.toString())));

        // Both reason codes are the contract of the registry's item rule.
        assertAll(
                () -> assertEquals("item_invalid", name.reason(), "an id outside the grammar is refused"),
                () -> assertEquals("source_invalid", kind.reason(), "a skill has no server source"));
    }

    @Test
    @DisplayName("level 1 names the file, the rule and the refused line, and the refusal writes nothing")
    void levelOneRefusal() {
        var supporting = word() + ".md";
        var line = word();
        var broken = Map.of(
                KitDigests.SKILL_FILE, "# " + word() + "\n\n<script>" + word() + "</script>\n",
                supporting, "see [the other](" + word() + "-missing.md)\n");
        var directory = write(outside.resolve(word()), broken);
        var violating = new KitIntakeFixture(base);
        expect(violating.rules.check(eq(itemId), anyObject())).andReturn(new SkillRules.Reading(
                List.of(new SkillRules.Violation(supporting, "command-allowlist", line)), word(),
                List.of()));

        var refusal = refused(violating.start().add(directoryRequest(itemId, directory)));
        var report = refusal.report();

        // The reasons are the closed refusal reasons of an extension skill; the rule names are level 1's own.
        assertAll(
                () -> assertEquals(KitIntake.LEVEL_ONE_REFUSED, refusal.reason(), "level 1 refuses the item"),
                () -> assertEquals(Set.of(KitDigests.SKILL_FILE, supporting), report.files(),
                        "both refused files are named"),
                () -> assertTrue(report.findings().stream().anyMatch(found -> "content_refused"
                                .equals(found.reason()) && KitDigests.SKILL_FILE.equals(found.file())),
                        "raw HTML is refused content"),
                () -> assertTrue(report.findings().stream()
                                .anyMatch(found -> "link_outside_skill".equals(found.rule())),
                        "a link that leaves the skill is refused"),
                () -> assertEquals(List.of(line), report.refusedLines(supporting).stream()
                        .filter(line::equals).toList(), "the refused command line is named"),
                () -> violating.assertNothingWritten(itemId));
    }

    @Test
    @DisplayName("a pin stated for a directory is held against its form before the directory is read (pin_invalid)")
    void statedPinOfADirectory() {
        var refusal = refused(fixture.start().add(directoryRequest(itemId, outside.resolve(id("no")))
                .toBuilder().pin(word()).build()));

        assertEquals("pin_invalid", refusal.reason(), "the malformed pin is refused unread");
    }

    @Test
    @DisplayName("level 1 holds a skill against its bounds: 16 files, 64 KiB a file, 256 KiB, UTF-8, no directory")
    void skillBounds() throws Exception {
        // The numbers are the bounds of an extension skill (MCP Tools § Skill Extensions).
        var crowded = outside.resolve(id("cr"));
        Files.createDirectories(crowded.resolve("references"));
        for (var index = 0; index < 17; index++) {
            Files.writeString(crowded.resolve("f%02d.md".formatted(index)), word());
        }
        var heavy = outside.resolve(id("he"));
        Files.createDirectories(heavy);
        Files.writeString(heavy.resolve(KitDigests.SKILL_FILE), "# " + word() + "\n");
        Files.writeString(heavy.resolve("large.md"), "x".repeat(64 * 1024 + 1));
        Files.write(heavy.resolve("binary.md"), new byte[]{(byte) 0xC3, (byte) 0x28});
        for (var index = 0; index < 5; index++) {
            Files.writeString(heavy.resolve("p%d.md".formatted(index)), "x ".repeat(30 * 1024));
        }
        var intake = fixture.start();

        var crowdedRules = rules(intake.check(crowded));
        var heavyRules = rules(intake.check(heavy));

        assertAll(
                () -> assertEquals(Set.of("no_subdirectory_or_link", "file_count", "skill_file_missing"),
                        crowdedRules, "a crowded directory breaks three bounds"),
                () -> assertEquals(Set.of("file_size", "utf8", "skill_size"), heavyRules,
                        "size and encoding are bounded too"),
                () -> fixture.assertNothingWritten(itemId));
    }

    private static Set<String> rules(KitLevelOneReport report) {
        return report.findings().stream().map(KitLevelOneReport.Finding::rule).collect(Collectors.toSet());
    }

    @Test
    @DisplayName("a release asset above the size of a file is refused by level 1 and leaves nothing behind")
    void releaseAssetTooLarge() {
        var text = "x".repeat(64 * 1024 + 1);
        var path = "/" + word() + "/SKILL.md";
        routing.on("GET", path, Routing.response(200, text, Map.of()));

        var refusal = refused(fixture.start().add(request(KitSourceKind.RELEASE_ASSET,
                root.resolve(path).toString()).toBuilder().pin(KitVerdictCache.digest(text))
                .releaseUrl(KitReleaseUrl.none()).build()));

        assertEquals(Set.of("file_size"), rules(refusal.report()), "the asset is above the size of a file");
        fixture.assertNothingWritten(itemId);
    }

    @Test
    @DisplayName("'kit check <directory>' gives the report an intake gives and writes nothing")
    void checkDirectory() {
        var directory = write(outside.resolve(word()), Map.of(KitDigests.SKILL_FILE,
                "# " + word() + "\n\n<script>" + word() + "</script>\n"));
        var intake = fixture.start();

        var checked = intake.check(directory);
        var refusal = refused(intake.add(directoryRequest(itemId, directory)));
        var clean = intake.check(write(outside.resolve(word()), files));
        var missing = intake.check(outside.resolve(word()));

        assertAll(
                () -> assertEquals(refusal.report(), checked, "the check reports as the intake does"),
                () -> assertTrue(checked.refused(), "the unsafe directory is refused"),
                () -> assertTrue(clean.findings().isEmpty(), "a skill within the rules has no finding"),
                () -> assertEquals("file_unreadable", missing.findings().getFirst().reason(),
                        "a missing directory is reported unreadable"),
                () -> fixture.assertNothingWritten(itemId));
    }
}
