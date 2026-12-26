/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import static de.planmarshall.core.kit.KitSelectionFixtures.itemLabels;
import static de.planmarshall.core.kit.KitSelectionFixtures.word;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.config.ProjectKit;
import de.planmarshall.core.kit.KitChange.Reason;

/**
 * {@link KitLevelOperations} and {@link KitLevel} (Kits § The Levels): every refusal of a switch-on with its matched
 * control, what a removal leaves, and the narrowing from the machine through the project to the epic. The refusal words
 * and the tool names of the grammar's edge are contracts; ids, jobs and tools are generated.
 */
@EnableGeneratorController
@DisplayName("Level operations of the kit")
class KitLevelOperationsTest {

    private static final ProjectKit EMPTY = ProjectKit.ofItems(List.of());
    private static final ItemLabels GENERAL = itemLabels("general", Set.of(), Set.of(), Set.of());
    private static final ItemLabels JAVA = itemLabels("java", Set.of(), Set.of(), Set.of());

    private final String job = "standards:" + word();
    private final KitItem shipped = new KitItem("shipped-" + word(), JAVA, job, null);
    private final KitItem team = new KitItem("team-" + word(), JAVA, job, null);
    private final KitItem other = new KitItem("other-" + word(), JAVA, job, null);
    private final KitItem own = new KitItem("own-" + word(), JAVA, "standards:" + word() + "-own", null);
    private final KitItem server = new KitItem("s" + word(), GENERAL, null, null);
    private final String read = "read." + word();
    private final String click = "click_" + word();
    private final KitOffer offer = offerOf(shipped, team, other, own, server);

    private KitOffer offerOf(KitItem... items) {
        return KitOffer.builder().items(List.of(items)).tools(Map.of(server.id(), Set.of(read, click)))
                .shipped(Set.of(shipped.id())).own(Set.of(own.id())).ecosystems(Set.of("java")).build();
    }

    private static KitAllowance tools(KitItem item, String... tools) {
        return new KitAllowance(item.id(), Set.of(tools), null);
    }

    private static KitAllowance replacing(KitItem item, KitItem replaced) {
        return new KitAllowance(item.id(), null, replaced.id());
    }

    /** The changed value, which the reader of the document must accept. */
    private static ProjectKit changed(KitChange change) {
        var kit = assertInstanceOf(KitChange.Changed.class, change, "the change should be made").kit();
        assertEquals(kit, ProjectKit.from(kit.toNode()), "the value should be read back as it is");
        return kit;
    }

    private ProjectKit allowed(ProjectKit kit, KitAllowance allowance) {
        return changed(KitLevelOperations.allow(kit, allowance, offer));
    }

    private ProjectKit denied(ProjectKit kit, KitItem item) {
        return changed(KitLevelOperations.deny(kit, item.id(), offer));
    }

    private static KitChange.Refused refused(Reason reason, KitChange change) {
        var refusal = assertInstanceOf(KitChange.Refused.class, change, "the change should be refused");
        assertEquals(reason, refusal.reason(), "the closed reason should be named");
        return refusal;
    }

    private List<String> inEffect(ProjectKit kit) {
        return KitLevel.of(kit, offer).items().stream().map(KitItem::id).toList();
    }

    @Nested
    @DisplayName("allow")
    class Allow {

        @Test
        @DisplayName("an item the level above does not offer is refused, and an offered one is switched on")
        void itemNotRegistered() {
            var unknown = "unknown-" + word();

            var refusal = refused(Reason.ITEM_NOT_REGISTERED,
                    KitLevelOperations.allow(EMPTY, KitAllowance.of(unknown), offer));

            assertAll(
                    () -> assertEquals("item_not_registered", refusal.reason().wire(), "the wire word is the specified one"),
                    () -> assertTrue(refusal.detail().contains(unknown), "the refusal should name the item"),
                    () -> assertEquals(Set.of(team.id()), allowed(EMPTY, KitAllowance.of(team.id())).items(),
                            "an offered item should be switched on"));
        }

        @Test
        @DisplayName("an item of an ecosystem the machine lacks is refused; general and an unlabelled item are not")
        void ecosystemNotOnMachine() {
            var python = new KitItem("python-" + word(), itemLabels("python", Set.of(), Set.of(), Set.of()), null, null);
            var plain = new KitItem("plain-" + word(), itemLabels(null, Set.of(), Set.of(), Set.of()), null, null);
            var wider = offerOf(python, plain, server);

            var refusal = refused(Reason.ECOSYSTEM_NOT_ON_MACHINE,
                    KitLevelOperations.allow(EMPTY, KitAllowance.of(python.id()), wider));

            assertAll(
                    () -> assertEquals("ecosystem_not_on_machine", refusal.reason().wire(),
                            "the wire word is the specified one"),
                    () -> assertEquals(Set.of(plain.id()),
                            changed(KitLevelOperations.allow(EMPTY, KitAllowance.of(plain.id()), wider)).items(),
                            "an unlabelled item should be allowed"),
                    () -> assertEquals(Set.of(server.id()),
                            changed(KitLevelOperations.allow(EMPTY, KitAllowance.of(server.id()), wider)).items(),
                            "an item of general should be allowed"));
        }

        @Test
        @DisplayName("a tool outside the server's list is refused with its name, and the offered ones are recorded")
        void toolNotOffered() {
            var missing = "missing_" + word();

            var refusal = refused(Reason.TOOL_NOT_OFFERED,
                    KitLevelOperations.allow(EMPTY, tools(server, read, missing), offer));

            assertAll(
                    () -> assertEquals("tool_not_offered", refusal.reason().wire(), "the wire word is the specified one"),
                    () -> assertTrue(refusal.detail().contains(missing) && !refusal.detail().contains(read),
                            "only the missing tool should be named"),
                    () -> assertEquals(Map.of(server.id(), Set.of(read)), allowed(EMPTY, tools(server, read)).tools(),
                            "the offered tool should be recorded"));
        }

        @Test
        @DisplayName("a skill offers no tool, and a tool name the document cannot hold is refused as not offered")
        void toolsOfNoServerAndOutsideTheGrammar() {
            var unnameable = "1" + word();
            var odd = KitOffer.builder().items(List.of(server)).tools(Map.of(server.id(), Set.of(unnameable)))
                    .shipped(Set.of()).own(Set.of()).ecosystems(Set.of()).build();

            assertAll(
                    () -> refused(Reason.TOOL_NOT_OFFERED, KitLevelOperations.allow(EMPTY, tools(team, read), offer)),
                    () -> refused(Reason.TOOL_NOT_OFFERED,
                            KitLevelOperations.allow(EMPTY, tools(server, unnameable), odd)));
        }

        @Test
        @DisplayName("stated tools take the place of the recorded ones, and an allow without tools keeps them")
        void pickOfTools() {
            var picked = allowed(EMPTY, tools(server, read));

            assertAll(
                    () -> assertEquals(Map.of(server.id(), Set.of(click)), allowed(picked, tools(server, click)).tools(),
                            "the new pick should replace the old one"),
                    () -> assertEquals(picked, allowed(picked, KitAllowance.of(server.id())),
                            "an allow without tools should keep the pick"),
                    () -> assertEquals(Map.of(), allowed(EMPTY, KitAllowance.of(server.id())).tools(),
                            "a server without a pick should have no tool"));
        }

        @Test
        @DisplayName("an item whose job another one in effect does is refused, naming the other")
        void providesConflict() {
            var withShipped = allowed(EMPTY, KitAllowance.of(shipped.id()));

            var refusal = refused(Reason.PROVIDES_CONFLICT,
                    KitLevelOperations.allow(withShipped, KitAllowance.of(team.id()), offer));

            assertAll(
                    () -> assertEquals("provides_conflict", refusal.reason().wire(), "the wire word is the specified one"),
                    () -> assertTrue(refusal.detail().contains(shipped.id()), "the refusal should name the other item"),
                    () -> assertEquals(Set.of(shipped.id(), own.id()),
                            allowed(withShipped, KitAllowance.of(own.id())).items(), "another job should be allowed"));
        }

        @Test
        @DisplayName("an item that replaces the other takes its place, and the replaced one is out of effect")
        void replaces() {
            var replaced = allowed(allowed(EMPTY, KitAllowance.of(shipped.id())), replacing(team, shipped));

            assertAll(
                    () -> assertEquals(Map.of(shipped.id(), team.id()), replaced.replacements(),
                            "the replacement should be recorded"),
                    () -> assertEquals(List.of(team.id()), inEffect(replaced), "only the new item should be in effect"));
        }

        @Test
        @DisplayName("a replacing item that is allowed again keeps its place, with new tools as well")
        void replacingItemAllowedAgain() {
            var first = new KitItem("first-" + word(), GENERAL, job, null);
            var second = new KitItem("s" + word(), GENERAL, job, null);
            var servers = KitOffer.builder().items(List.of(first, second)).tools(Map.of(second.id(), Set.of(read, click)))
                    .shipped(Set.of()).own(Set.of()).ecosystems(Set.of()).build();
            var on = new ProjectKit(Set.of(first.id(), second.id()), Map.of(second.id(), Set.of(read)), Set.of(),
                    Map.of(first.id(), second.id()));
            var firstDenied = new ProjectKit(Set.of(second.id()), Map.of(), Set.of(), on.replacements());

            var widened = changed(KitLevelOperations.allow(on, tools(second, read, click), servers));

            assertAll(
                    () -> assertEquals(Set.of(read, click), widened.tools().get(second.id()), "the tools should be wider"),
                    () -> assertEquals(on.replacements(), widened.replacements(), "the replacement should be kept"),
                    () -> assertEquals(on, changed(KitLevelOperations.allow(on, KitAllowance.of(second.id()), servers)),
                            "an allow of what is on changes nothing"),
                    () -> assertEquals(on, changed(KitLevelOperations.allow(on,
                                    new KitAllowance(second.id(), null, first.id()), servers)),
                            "the same replacement again changes nothing"),
                    () -> assertEquals(firstDenied, changed(KitLevelOperations.allow(firstDenied,
                            KitAllowance.of(second.id()), servers)), "no replacement should be lost silently"));
        }

        @Test
        @DisplayName("an item whose job a switched-on one does that waits for its ecosystem is refused, or replaces it")
        void rivalWithoutItsEcosystem() {
            var python = new KitItem("python-" + word(), itemLabels("python", Set.of(), Set.of(), Set.of()), job, null);
            var later = KitOffer.builder().items(List.of(python, team)).tools(Map.of()).shipped(Set.of()).own(Set.of())
                    .ecosystems(Set.of("java", "python")).build();
            var today = offerOf(python, team);
            var kit = changed(KitLevelOperations.allow(EMPTY, KitAllowance.of(python.id()), later));

            var refusal = refused(Reason.PROVIDES_CONFLICT,
                    KitLevelOperations.allow(kit, KitAllowance.of(team.id()), today));
            var replaced = changed(KitLevelOperations.allow(kit, replacing(team, python), today));

            assertAll(
                    () -> assertTrue(refusal.detail().contains(python.id()), "the refusal should name the waiting item"),
                    () -> assertTrue(refusal.detail().contains("waits for its ecosystem"),
                            "the refusal should say why it is not seen"),
                    () -> assertEquals(List.of(team), KitLevel.of(replaced, later).items(),
                            "one item should do the job once it returns"));
        }

        @Test
        @DisplayName("an item in effect while its replacement waits or is not offered keeps that replacement when allowed")
        void itemOfAWaitingReplacement() {
            var held = new KitItem("s" + word(), GENERAL, job, null);
            var python = new KitItem("python-" + word(), itemLabels("python", Set.of(), Set.of(), Set.of()), job, null);
            var on = new ProjectKit(Set.of(held.id(), python.id()), Map.of(), Set.of(), Map.of(held.id(), python.id()));
            var waiting = KitOffer.builder().items(List.of(held, python)).tools(Map.of(held.id(), Set.of(read)))
                    .shipped(Set.of()).own(Set.of()).ecosystems(Set.of()).build();
            var gone = KitOffer.builder().items(List.of(held)).tools(waiting.tools()).shipped(Set.of()).own(Set.of())
                    .ecosystems(Set.of()).build();
            var widened = new ProjectKit(on.items(), Map.of(held.id(), Set.of(read)), Set.of(), on.replacements());

            assertAll(
                    () -> assertEquals(widened, changed(KitLevelOperations.allow(on, tools(held, read), waiting)),
                            "the tools should be wider while it waits"),
                    () -> assertEquals(widened, changed(KitLevelOperations.allow(on, tools(held, read), gone)),
                            "the replacement should not be lost silently"),
                    () -> assertEquals(Map.of(python.id(), held.id()),
                            changed(KitLevelOperations.allow(on, replacing(held, python), waiting)).replacements(),
                            "the replacement can be turned round"));
        }

        @Test
        @DisplayName("tools stated for an item that is no server are not recorded")
        void noToolsOfASkill() {
            assertEquals(ProjectKit.ofItems(List.of(team.id())), allowed(EMPTY, tools(team)),
                    "a skill should have no entry of tools");
        }

        @Test
        @DisplayName("a replacement of an unknown item, of another job or of the item itself is refused")
        void replacementInvalid() {
            var unknown = new KitItem("unknown-" + word(), JAVA, job, null);

            assertAll(
                    () -> refused(Reason.REPLACEMENT_INVALID,
                            KitLevelOperations.allow(EMPTY, replacing(team, unknown), offer)),
                    () -> refused(Reason.REPLACEMENT_INVALID,
                            KitLevelOperations.allow(EMPTY, replacing(team, own), offer)),
                    () -> refused(Reason.REPLACEMENT_INVALID,
                            KitLevelOperations.allow(EMPTY, replacing(team, team), offer)),
                    () -> refused(Reason.REPLACEMENT_INVALID,
                            KitLevelOperations.allow(EMPTY, replacing(server, server), offer)));
        }

        @Test
        @DisplayName("a switched off item is no longer switched off once it is allowed or replaced")
        void switchedOffBefore() {
            var off = denied(EMPTY, shipped);

            assertAll(
                    () -> assertEquals(Set.of(shipped.id()), off.switchedOff(), "the shipped item should be off"),
                    () -> assertEquals(Set.of(), allowed(off, KitAllowance.of(shipped.id())).switchedOff(),
                            "an allowed item should not stay off"),
                    () -> assertEquals(Set.of(), allowed(off, replacing(team, shipped)).switchedOff(),
                            "a replaced item should not stay off"));
        }

        @Test
        @DisplayName("a replaced item takes its place back by replacing its replacement, without a circle")
        void placeTakenBack() {
            var chain = allowed(allowed(allowed(EMPTY, KitAllowance.of(shipped.id())), replacing(team, shipped)),
                    replacing(other, team));

            refused(Reason.PROVIDES_CONFLICT, KitLevelOperations.allow(chain, KitAllowance.of(team.id()), offer));
            var back = allowed(chain, replacing(team, other));

            assertEquals(List.of(team.id()), inEffect(back), "the item should be the only one of its job");
            assertEquals(List.of(other.id()), inEffect(denied(back, team)), "its removal should bring back one item");
        }

        @Test
        @DisplayName("an item that refines one of its own layer is refused, and one that refines a layer above is not")
        void refinesInvalid() {
            var practice = "practice:" + word();
            var general = new KitItem("general-" + word(), GENERAL, practice, null);
            var beside = new KitItem("beside-" + word(), GENERAL, null, practice);
            var below = new KitItem("below-" + word(), JAVA, null, practice);
            var wider = offerOf(general, beside, below);
            var kit = ProjectKit.ofItems(List.of(general.id()));
            var refining = ProjectKit.ofItems(List.of(beside.id()));

            var refusal = refused(Reason.REFINES_INVALID,
                    KitLevelOperations.allow(kit, KitAllowance.of(beside.id()), wider));

            assertAll(
                    () -> assertEquals("refines_invalid", refusal.reason().wire(), "the wire word is the documented one"),
                    () -> assertTrue(refusal.detail().contains(general.id()), "the refusal should name the refined item"),
                    () -> refused(Reason.REFINES_INVALID,
                            KitLevelOperations.allow(refining, KitAllowance.of(general.id()), wider)),
                    () -> assertEquals(Set.of(general.id(), below.id()),
                            changed(KitLevelOperations.allow(kit, KitAllowance.of(below.id()), wider)).items(),
                            "a refining item of a layer below is allowed"));
        }
    }

    @Nested
    @DisplayName("deny")
    class Deny {

        @Test
        @DisplayName("a server is removed with its tools, and an item the level does not have changes nothing")
        void removesTheEntry() {
            var kit = allowed(allowed(EMPTY, tools(server, read)), KitAllowance.of(team.id()));

            assertAll(
                    () -> assertEquals(ProjectKit.ofItems(List.of(team.id())), denied(kit, server),
                            "the server should go with its tools"),
                    () -> assertEquals(kit, denied(kit, own), "an item that is not on should change nothing"));
        }

        @Test
        @DisplayName("an item the level above no longer offers can still be removed")
        void removesAnUnofferedItem() {
            var gone = "gone-" + word();

            var kit = changed(KitLevelOperations.deny(ProjectKit.ofItems(List.of(gone)), gone, offer));

            assertEquals(EMPTY, kit, "the entry should be removed all the same");
        }

        @Test
        @DisplayName("a shipped item is recorded as switched off, another one is only removed")
        void shippedIsSwitchedOff() {
            var kit = ProjectKit.ofItems(List.of(shipped.id(), own.id()));

            assertAll(
                    () -> assertEquals(new ProjectKit(Set.of(own.id()), Map.of(), Set.of(shipped.id()), Map.of()),
                            denied(kit, shipped), "the shipped item should be recorded as off"),
                    () -> assertEquals(ProjectKit.ofItems(List.of(shipped.id())), denied(kit, own),
                            "the other item should leave no trace"));
        }

        @Test
        @DisplayName("denying a replacement brings the replaced item back; denying the replaced one keeps it away")
        void replacedItem() {
            var kit = allowed(allowed(EMPTY, KitAllowance.of(shipped.id())), replacing(team, shipped));

            assertAll(
                    () -> assertEquals(ProjectKit.ofItems(List.of(shipped.id())), denied(kit, team),
                            "the shipped item should do its job again"),
                    () -> assertEquals(Set.of(), denied(denied(kit, shipped), team).items(),
                            "an item denied while replaced stays away"));
        }

        @Test
        @DisplayName("a shipped item stays switched off when its replacement goes, denied before it or while replaced")
        void switchOffOutlivesTheReplacement() {
            var off = new ProjectKit(Set.of(), Map.of(), Set.of(shipped.id()), Map.of());
            var replaced = allowed(allowed(EMPTY, KitAllowance.of(shipped.id())), replacing(team, shipped));

            assertAll(
                    () -> assertEquals(off, denied(denied(replaced, shipped), team), "denied while it was replaced"),
                    () -> assertEquals(off, denied(allowed(off, replacing(team, shipped)), team),
                            "switched off before it was replaced"));
        }

        @Test
        @DisplayName("a removal that would bring back an item another one may not refine is refused")
        void refinedItemReturns() {
            var general = new KitItem("general-" + word(), GENERAL, job, null);
            var refining = new KitItem("refining-" + word(), JAVA, null, job);
            var wider = offerOf(shipped, general, refining);
            var kit = changed(KitLevelOperations.allow(changed(KitLevelOperations.allow(
                    ProjectKit.ofItems(List.of(shipped.id())), replacing(general, shipped), wider)),
                    KitAllowance.of(refining.id()), wider));

            var refusal = refused(Reason.REFINES_INVALID, KitLevelOperations.deny(kit, general.id(), wider));

            assertAll(
                    () -> assertTrue(refusal.detail().contains(shipped.id()), "the returning item should be named"),
                    () -> assertInstanceOf(KitChange.Changed.class,
                            KitLevelOperations.deny(kit, refining.id(), wider), "the refining item may go"));
        }

        @Test
        @DisplayName("the removal of a link of a chain of replacements keeps the last item in effect")
        void linkOfAChain() {
            var chain = allowed(allowed(allowed(EMPTY, KitAllowance.of(shipped.id())), replacing(team, shipped)),
                    replacing(other, team));

            var shorter = denied(chain, team);

            assertEquals(List.of(other.id()), inEffect(shorter), "the last replacement should stay in effect");
            assertEquals(List.of(shipped.id()), inEffect(denied(shorter, other)), "then the first item should return");
        }

        @Test
        @DisplayName("a removal that would bring back two items of one job is refused")
        void twoItemsOfOneJob() {
            // Only a document written by hand can replace two items of one job by the same one.
            var kit = new ProjectKit(Set.of(shipped.id(), team.id(), other.id()), Map.of(), Set.of(),
                    Map.of(shipped.id(), other.id(), team.id(), other.id()));

            var refusal = refused(Reason.PROVIDES_CONFLICT, KitLevelOperations.deny(kit, other.id(), offer));

            assertTrue(refusal.detail().contains(shipped.id()) && refusal.detail().contains(team.id()),
                    "the refusal should name both items");
        }

        @Test
        @DisplayName("denied tools are taken back and the server stays on, also without a tool")
        void deniedTools() {
            var kit = allowed(EMPTY, tools(server, read, click));

            assertAll(
                    () -> assertEquals(Map.of(server.id(), Set.of(click)),
                            KitLevelOperations.denyTools(kit, server.id(), Set.of(read)).tools(),
                            "the denied tool should be taken back"),
                    () -> assertEquals(Map.of(server.id(), Set.of()),
                            KitLevelOperations.denyTools(kit, server.id(), Set.of(read, click)).tools(),
                            "the server should stay without a tool"),
                    () -> assertEquals(kit, KitLevelOperations.denyTools(kit, team.id(), Set.of(read)),
                            "an item without tools should change nothing"));
        }
    }

    @Nested
    @DisplayName("narrowing")
    class Narrowing {

        private final ProjectKit projectKit = new ProjectKit(Set.of(shipped.id(), server.id()),
                Map.of(server.id(), Set.of(read)), Set.of(), Map.of());
        private final KitLevel project = KitLevel.of(projectKit, offer);
        private final KitOffer epicOffer = offer.forEpic(project);

        private KitLevel epic(@Nullable ProjectKit selection) {
            return KitLevel.ofEpic(selection, project, offer);
        }

        private List<String> epicItems(ProjectKit selection) {
            return epic(selection).items().stream().map(KitItem::id).toList();
        }

        @Test
        @DisplayName("a shipped item the machine switched off is absent from the project and the epic that name it")
        void switchedOffAtTheMachine() {
            var without = offerOf(team, other, own, server);
            var kit = ProjectKit.ofItems(List.of(shipped.id(), own.id()));
            var narrowed = KitLevel.of(kit, without);

            assertAll(
                    () -> assertEquals(List.of(own), narrowed.items(), "the project should lack the item"),
                    () -> assertEquals(List.of(own), KitLevel.ofEpic(kit, narrowed, without).items(),
                            "the epic should lack the item"),
                    () -> assertEquals(List.of(shipped, own), KitLevel.of(kit, offer).items(),
                            "with the item on both should be there"));
        }

        @Test
        @DisplayName("an item whose ecosystem the machine no longer has is absent below")
        void ecosystemRemoved() {
            var without = KitOffer.builder().items(offer.items()).tools(offer.tools()).shipped(offer.shipped())
                    .own(offer.own()).ecosystems(Set.of()).build();

            assertEquals(List.of(server), KitLevel.of(projectKit, without).items(),
                    "only the item of general should be left");
        }

        @Test
        @DisplayName("a tool the server no longer offers is absent below")
        void toolRemoved() {
            var without = KitOffer.builder().items(offer.items()).tools(Map.of(server.id(), Set.of(click)))
                    .shipped(offer.shipped()).own(offer.own()).ecosystems(offer.ecosystems()).build();

            assertEquals(Map.of(server.id(), Set.of()), KitLevel.of(projectKit, without).tools(),
                    "the removed tool should not be allowed");
        }

        @Test
        @DisplayName("an epic picks from the project's whitelist and the project's own items and from nothing else")
        void epicWithinTheProject() {
            var selection = ProjectKit.ofItems(List.of(shipped.id(), own.id(), team.id()));

            assertAll(
                    () -> assertEquals(List.of(shipped.id(), own.id()), epicItems(selection),
                            "the item outside the whitelist should be absent"),
                    () -> refused(Reason.ITEM_NOT_REGISTERED,
                            KitLevelOperations.allow(EMPTY, KitAllowance.of(team.id()), epicOffer)),
                    () -> assertEquals(Set.of(own.id()),
                            changed(KitLevelOperations.allow(EMPTY, KitAllowance.of(own.id()), epicOffer)).items(),
                            "the project's own item may be adopted"));
        }

        @Test
        @DisplayName("an epic has only the tools its project allows")
        void epicTools() {
            var selection = new ProjectKit(Set.of(server.id()), Map.of(server.id(), Set.of(read, click)), Set.of(),
                    Map.of());

            assertAll(
                    () -> assertEquals(Map.of(server.id(), Set.of(read)), epic(selection).tools(),
                            "the tool the project lacks should be absent"),
                    () -> refused(Reason.TOOL_NOT_OFFERED,
                            KitLevelOperations.allow(EMPTY, tools(server, click), epicOffer)));
        }

        @Test
        @DisplayName("an epic without a selection has what its project has, and one of no item has nothing")
        void absentAndEmptySelection() {
            assertAll(
                    () -> assertEquals(project, epic(null), "without a selection the project's level holds"),
                    () -> assertEquals(new KitLevel(List.of(), Map.of()), epic(EMPTY),
                            "a selection of no item should be empty"));
        }

        @Test
        @DisplayName("an item replaced in the project is not offered to its epics")
        void replacedInTheProject() {
            var kit = allowed(allowed(EMPTY, KitAllowance.of(shipped.id())), replacing(team, shipped));

            var offered = offer.forEpic(KitLevel.of(kit, offer));

            assertEquals(List.of(team.id(), own.id()), offered.items().stream().map(KitItem::id).toList(),
                    "only what is in effect should be offered");
        }

        @Test
        @DisplayName("a replaced item is in effect again where its replacement is not offered any more")
        void replacementGone() {
            var kit = allowed(allowed(EMPTY, KitAllowance.of(shipped.id())), replacing(team, shipped));

            assertEquals(List.of(shipped), KitLevel.of(kit, offerOf(shipped, server)).items(),
                    "the shipped item should do its job again");
        }
    }

    @Nested
    @DisplayName("check of a whole level")
    class Check {

        private Optional<Reason> reason(ProjectKit kit, KitOffer from) {
            return KitLevelOperations.check(kit, from).map(KitChange.Refused::reason);
        }

        @Test
        @DisplayName("a level that keeps its rules has no refusal")
        void valid() {
            var kit = new ProjectKit(Set.of(shipped.id(), team.id(), server.id()), Map.of(server.id(), Set.of(read)),
                    Set.of(), Map.of(shipped.id(), team.id()));

            assertEquals(Optional.empty(), reason(kit, offer), "a level within its offer should pass");
        }

        @Test
        @DisplayName("a replacement between items of no job or of two jobs is refused and takes no item out of effect")
        void replacementWithoutACommonJob() {
            var jobless = new KitItem("jobless-" + word(), JAVA, null, null);
            var wider = offerOf(shipped, own, server, jobless);
            var noJob = new ProjectKit(Set.of(server.id(), jobless.id()), Map.of(), Set.of(),
                    Map.of(server.id(), jobless.id()));
            var twoJobs = new ProjectKit(Set.of(shipped.id(), own.id()), Map.of(), Set.of(),
                    Map.of(shipped.id(), own.id()));

            assertAll(
                    () -> assertEquals(List.of(server, jobless), KitLevel.of(noJob, wider).items(),
                            "both items should stay in effect"),
                    () -> assertEquals(Optional.of(Reason.REPLACEMENT_INVALID), reason(noJob, wider),
                            "a replacement without a job is refused"),
                    () -> assertEquals(Optional.of(Reason.REPLACEMENT_INVALID), reason(twoJobs, wider),
                            "a replacement of another job is refused"));
        }

        @Test
        @DisplayName("two items of one job after the machine offers one again are found, with the reason to give")
        void itemReturnsToTheMachine() {
            var kit = ProjectKit.ofItems(List.of(shipped.id()));
            var changed = changed(KitLevelOperations.allow(kit, KitAllowance.of(team.id()), offerOf(team, own, server)));

            assertEquals(Optional.of(Reason.PROVIDES_CONFLICT), reason(changed, offer),
                    "the check after a machine change should tell");
        }

        @Test
        @DisplayName("each rule a level can break is refused with its reason")
        void broken() {
            var refining = new KitItem("refining-" + word(), JAVA, null, job);
            var python = new KitItem("python-" + word(), itemLabels("python", Set.of(), Set.of(), Set.of()), null, null);
            var wider = offerOf(shipped, team, server, refining, python);
            var tooMany = new ProjectKit(Set.of(server.id()), Map.of(server.id(), Set.of("more_" + word())), Set.of(),
                    Map.of());

            assertAll(
                    () -> assertEquals(Optional.of(Reason.ITEM_NOT_REGISTERED),
                            reason(ProjectKit.ofItems(List.of("unknown-" + word())), wider), "an unknown item is refused"),
                    () -> assertEquals(Optional.of(Reason.ECOSYSTEM_NOT_ON_MACHINE),
                            reason(ProjectKit.ofItems(List.of(python.id())), wider), "a missing ecosystem is refused"),
                    () -> assertEquals(Optional.of(Reason.TOOL_NOT_OFFERED), reason(tooMany, wider),
                            "a tool outside the list is refused"),
                    () -> assertEquals(Optional.of(Reason.PROVIDES_CONFLICT),
                            reason(ProjectKit.ofItems(List.of(shipped.id(), team.id())), wider),
                            "two items of one job are refused"),
                    () -> assertEquals(Optional.of(Reason.REFINES_INVALID),
                            reason(ProjectKit.ofItems(List.of(shipped.id(), refining.id())), wider),
                            "a refines within one layer is refused"));
        }
    }

    @Test
    @DisplayName("any sequence of operations gives a value the document's reader accepts, with one item per job")
    void anySequence() {
        var items = List.of(shipped, team, other, own, server);
        var picks = Generators.integers(0, items.size() - 1);
        var kinds = Generators.integers(0, 3);
        for (var sequence = 0; sequence < 200; sequence++) {
            var kit = EMPTY;
            for (var step = 0; step < 12; step++) {
                var item = items.get(picks.next());
                var change = switch (kinds.next()) {
                    case 0 -> KitLevelOperations.allow(kit, KitAllowance.of(item.id()), offer);
                    case 1 -> KitLevelOperations.allow(kit, replacing(item, items.get(picks.next())), offer);
                    case 2 -> KitLevelOperations.deny(kit, item.id(), offer);
                    default -> KitLevelOperations.allow(kit, tools(server, read), offer);
                };
                kit = change instanceof KitChange.Changed(var next) ? changed(new KitChange.Changed(next)) : kit;
                assertEquals(Optional.empty(), KitLevelOperations.check(kit, offer), "the level should keep its rules");
            }
        }
    }

    @Test
    @DisplayName("any sequence of operations keeps the rules for the day the machine has every ecosystem")
    void anySequenceWhileAnEcosystemComesAndGoes() {
        var python = new KitItem("python-" + word(), itemLabels("python", Set.of(), Set.of(), Set.of()), job, null);
        var items = List.of(shipped, team, python, own);
        var complete = KitOffer.builder().items(items).tools(Map.of()).shipped(offer.shipped()).own(offer.own())
                .ecosystems(Set.of("java", "python")).build();
        var offers = List.of(complete, offerOf(shipped, team, python, own));
        var picks = Generators.integers(0, items.size() - 1);
        var kinds = Generators.integers(0, 2);
        for (var sequence = 0; sequence < 200; sequence++) {
            var kit = EMPTY;
            for (var step = 0; step < 12; step++) {
                var item = items.get(picks.next());
                var today = offers.get(step % 2);
                var change = switch (kinds.next()) {
                    case 0 -> KitLevelOperations.allow(kit, KitAllowance.of(item.id()), today);
                    case 1 -> KitLevelOperations.allow(kit, replacing(item, items.get(picks.next())), today);
                    default -> KitLevelOperations.deny(kit, item.id(), today);
                };
                kit = change instanceof KitChange.Changed(var next) ? changed(new KitChange.Changed(next)) : kit;
                assertEquals(Optional.empty(), KitLevelOperations.check(kit, complete), "no two should ever meet");
            }
        }
    }

    @Test
    @DisplayName("a removal is never refused after operations alone")
    void removalAfterOperations() {
        var items = List.of(shipped, team, other);
        var picks = Generators.integers(0, items.size() - 1);
        for (var sequence = 0; sequence < 200; sequence++) {
            var kit = EMPTY;
            for (var step = 0; step < 8; step++) {
                var change = KitLevelOperations.allow(kit, replacing(items.get(picks.next()), items.get(picks.next())),
                        offer);
                kit = change instanceof KitChange.Changed(var next) ? next : kit;
                for (var item : items) {
                    assertInstanceOf(KitChange.Changed.class, KitLevelOperations.deny(kit, item.id(), offer),
                            "a removal should always be possible");
                }
            }
        }
    }
}
