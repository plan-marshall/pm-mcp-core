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
 * Forgejo for PM-MCP: the native REST client of Codeberg and every Forgejo or Gitea forge
 * ({@link de.planmarshall.provider.forgejo.ForgejoClient}) over the shared HTTP base of
 * {@code pm-provider-http}, its adapter of the CI contract
 * ({@link de.planmarshall.provider.forgejo.ForgejoCiProvider}), and the unauthenticated host probe of the
 * derived fact {@code ci_provider} ({@link de.planmarshall.provider.forgejo.ForgejoHostProbe}).
 */
@NullMarked
package de.planmarshall.provider.forgejo;

import org.jspecify.annotations.NullMarked;
