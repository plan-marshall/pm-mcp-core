/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci.testing.generators;

import java.util.List;
import lombok.Builder;

/**
 * The generated fields of one pull request or merge request: the two texts, the author's login, both branches, the
 * head commit id, the three paths of the change and the target project id. One fixture serves both adapters of the CI
 * contract, because the write of a pull request has one shape; {@code targetProjectId} is the field only GitLab's wire
 * format carries, and GitHub's adapter ignores it.
 *
 * @param title the title of the pull request
 * @param body the body of the pull request
 * @param author the login of the pull request's author
 * @param baseBranch the branch the change goes into
 * @param headBranch the branch the change comes from
 * @param headSha the full commit id of the head
 * @param paths the three paths of the change, in descending order
 * @param targetProjectId the id of the project the change goes into, the field GitLab alone carries
 * @since 0.1
 */
@Builder
public record PullRequestFixture(String title, String body, String author, String baseBranch, String headBranch,
                                 String headSha, List<String> paths, int targetProjectId) {
}
