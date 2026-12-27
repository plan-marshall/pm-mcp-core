/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
/**
 * The kit's selection engine as plain values: the closed label vocabulary, the task labels closure and match rule,
 * the layer order, the {@code provides} check over an enabled set, the technology detection with its evidence, the
 * file attribution, the detected kit facts of a project, its default whitelist, the levels of the kit with their
 * operations, the labels of a deliverable, and the kit of a task.
 * <p>
 * The vocabulary ({@link de.planmarshall.core.kit.KitVocabulary}) is the compiled seed built from
 * {@link de.planmarshall.core.domain.KitDeclaration}s plus operator technologies and aliases; it refuses a label on two
 * axes, a technology of two ecosystems or two different definitions, a parent outside its ecosystem or a parent cycle,
 * a technology without a detection rule, an alias that is a second label or names an unknown target, an operator
 * technology naming an unknown label, and an operator technology shadowing a compiled one. The compiled seed carries the
 * six compiled ecosystems, their seed technologies with their detection rules, the five concerns and five activities.
 * <p>
 * {@link de.planmarshall.core.kit.TaskLabels} closes a task's labels by adding technology parents and the concerns its
 * technologies imply, and matches an item per axis: an item of the ecosystem {@code general} passes the ecosystem axis
 * for every task, an unlabelled item matches no task, and a {@code general} item without another label is universal.
 * {@link de.planmarshall.core.kit.KitOrder} orders matched items general first, then ecosystem, then technology, with a
 * refining item after the item it refines. {@link de.planmarshall.core.kit.ProvidesCheck} refuses a switch-on whose
 * {@code provides} an enabled item already holds with {@code provides_conflict}, admits a replacement for one level,
 * and re-checks a whole enabled set.
 * <p>
 * {@link de.planmarshall.core.kit.TechnologyDetector} runs the technologies' detection rules over a module's facts and
 * returns the module's ecosystems and its detected technologies, each with the evidence of the first predicate of the
 * rule that held. {@link de.planmarshall.core.kit.FileAttributor} attributes a changed file to at most one technology,
 * the more literal claim winning and a tie naming its contenders. {@link de.planmarshall.core.kit.ModuleKit} is the
 * kit facts of one module record and {@link de.planmarshall.core.kit.DetectedKit} their union for a project, with what
 * the project's files show, within the machine's ecosystems; a module of another ecosystem is named, except one of
 * {@code docs}.
 * <p>
 * {@link de.planmarshall.core.kit.DefaultWhitelist} answers the whitelist of a project as a
 * {@link de.planmarshall.core.kit.ProjectWhitelist}, whose cases keep the operator's choice, also of nothing, apart from the
 * default. {@link de.planmarshall.core.kit.KitLevel} is what a level has in effect, computed from its choice and the
 * {@link de.planmarshall.core.kit.KitOffer} of the level above; {@link de.planmarshall.core.kit.KitLevelOperations}
 * changes the choice or refuses, with {@link de.planmarshall.core.kit.RefinesCheck} for an item that refines one of no
 * higher layer.
 * <p>
 * {@link de.planmarshall.core.kit.DeliverableLabeller} derives the labels of a deliverable, each with its source, from
 * its module's kit facts and the files it changes, and takes the additions of the role {@code outline}.
 * {@link de.planmarshall.core.kit.TaskKitResolver} selects a task's kit from the plan's
 * {@link de.planmarshall.core.kit.BoundSet} and explains every item;
 * {@link de.planmarshall.core.kit.TaskKitBound} reports a kit above the task kit bound as a finding.
 * <p>
 * Specification: {@code doc/specification/kits/03-labels-and-match.adoc};
 * {@code doc/specification/kits/04-levels-and-selection.adoc}; developer guide:
 * {@code pm-core/doc/developer/core-kit.adoc}.
 */
@NullMarked
package de.planmarshall.core.kit;

import org.jspecify.annotations.NullMarked;
