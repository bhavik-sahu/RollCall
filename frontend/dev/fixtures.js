/**
 * Rich realistic fixtures for local development (node frontend/dev/mock-api.js).
 * Shapes match the backend DTOs documented in README.md.
 */

export function createInitialStore() {
  const wsMainId = "11111111-1111-4111-8111-111111111111";
  const wsEmptyId = "22222222-2222-4222-8222-222222222222";
  const repoApiId = "aaaa1111-1111-4111-8111-111111111111";
  const repoWebId = "bbbb2222-2222-4222-8222-222222222222";

  const now = new Date("2026-12-20T12:00:00Z");
  const isoAgo = (hours) => new Date(now.getTime() - hours * 3600_000).toISOString();
  const dayStr = (daysAgo) => new Date(now.getTime() - daysAgo * 86400_000).toISOString().slice(0, 10);

  const contributors = [
    {
      githubId: 101,
      login: "aaravm-acme",
      displayName: "Aarav Mehta",
      avatarUrl: "https://avatars.githubusercontent.com/u/101?v=4",
      memberLinked: true,
      role: "PM",
      repos: [{ id: repoApiId, fullName: "acme/api-server" }, { id: repoWebId, fullName: "acme/web-app" }],
      lastActivityAt: isoAgo(1),
      counts: { prsOpened: 4, prsMerged: 3, reviewsGiven: 11, commits: 18, openPrs: 1 },
      daysSinceLastActivity: 0
    },
    {
      githubId: 102,
      login: "sarak-acme",
      displayName: "Sara Khan",
      avatarUrl: "https://avatars.githubusercontent.com/u/102?v=4",
      memberLinked: true,
      role: "DEVELOPER",
      repos: [{ id: repoApiId, fullName: "acme/api-server" }],
      lastActivityAt: isoAgo(2),
      counts: { prsOpened: 5, prsMerged: 2, reviewsGiven: 4, commits: 22, openPrs: 3 },
      daysSinceLastActivity: 0
    },
    {
      githubId: 103,
      login: "rohand-acme",
      displayName: "Rohan Das",
      avatarUrl: "https://avatars.githubusercontent.com/u/103?v=4",
      memberLinked: true,
      role: "DEVELOPER",
      repos: [{ id: repoApiId, fullName: "acme/api-server" }],
      lastActivityAt: isoAgo(96),
      counts: { prsOpened: 1, prsMerged: 0, reviewsGiven: 1, commits: 3, openPrs: 1 },
      daysSinceLastActivity: 4
    },
    {
      githubId: 104,
      login: "arjunp-acme",
      displayName: "Arjun Patel",
      avatarUrl: "https://avatars.githubusercontent.com/u/104?v=4",
      memberLinked: true,
      role: "DEVELOPER",
      repos: [{ id: repoApiId, fullName: "acme/api-server" }, { id: repoWebId, fullName: "acme/web-app" }],
      lastActivityAt: isoAgo(4),
      counts: { prsOpened: 3, prsMerged: 2, reviewsGiven: 5, commits: 14, openPrs: 1 },
      daysSinceLastActivity: 0
    },
    {
      githubId: 105,
      login: "priyan-acme",
      displayName: "Priya Nair",
      avatarUrl: "https://avatars.githubusercontent.com/u/105?v=4",
      memberLinked: true,
      role: "DEVELOPER",
      repos: [{ id: repoWebId, fullName: "acme/web-app" }],
      lastActivityAt: isoAgo(5),
      counts: { prsOpened: 3, prsMerged: 2, reviewsGiven: 6, commits: 16, openPrs: 1 },
      daysSinceLastActivity: 0
    },
    {
      githubId: 106,
      login: "ext-contrib",
      displayName: "ext-contrib",
      avatarUrl: null,
      memberLinked: false,
      role: null,
      repos: [{ id: repoWebId, fullName: "acme/web-app" }],
      lastActivityAt: isoAgo(12),
      counts: { prsOpened: 1, prsMerged: 1, reviewsGiven: 0, commits: 4, openPrs: 0 },
      daysSinceLastActivity: 0
    }
  ];

  const makePr = (idx, overrides) => ({
    id: `pr-uuid-${String(idx).padStart(4, "0")}`,
    repo: idx % 2 === 0
      ? { id: repoWebId, fullName: "acme/web-app" }
      : { id: repoApiId, fullName: "acme/api-server" },
    number: 140 + idx,
    title: `PR #${140 + idx}`,
    state: "open",
    draft: false,
    author: { githubId: 102, login: "sarak-acme", memberLinked: true },
    headRef: `feat/change-${140 + idx}`,
    baseRef: "main",
    additions: 120,
    deletions: 35,
    changedFiles: 5,
    createdAt: isoAgo(24 + idx),
    updatedAt: isoAgo(2 + idx),
    mergedAt: null,
    closedAt: null,
    ageDays: Math.floor((24 + idx) / 24),
    ciStatus: "PASSING",
    reviewSummary: { approvals: 0, changesRequested: 0, comments: 0, reviewers: [] },
    reviews: [],
    commits: [
      {
        shortSha: `a1b2c${idx}`,
        sha: `a1b2c${idx}000000000000000000000000000000000`,
        subject: `Implement change ${140 + idx}`,
        author: { githubId: 102, login: "sarak-acme" },
        committedAt: isoAgo(4 + idx)
      }
    ],
    checkRuns: [
      { name: "build-and-test", status: "completed", conclusion: "success" }
    ],
    ...overrides
  });

  const pullRequests = [
    makePr(1, {
      number: 141,
      title: "Enforce tenant isolation on workspace invites",
      state: "open",
      author: { githubId: 102, login: "sarak-acme", memberLinked: true },
      additions: 940,
      deletions: 120,
      changedFiles: 14,
      createdAt: isoAgo(96),
      updatedAt: isoAgo(72),
      ageDays: 4,
      ciStatus: "PASSING",
      reviewSummary: { approvals: 0, changesRequested: 0, comments: 0, reviewers: [] }
    }),
    makePr(2, {
      number: 142,
      title: "Refactor JWT parser & RS256 key rotation",
      state: "open",
      author: { githubId: 104, login: "arjunp-acme", memberLinked: true },
      createdAt: isoAgo(80),
      updatedAt: isoAgo(8),
      ageDays: 3,
      ciStatus: "FAILING",
      reviewSummary: { approvals: 0, changesRequested: 1, comments: 1, reviewers: ["aaravm-acme"] },
      reviews: [{ reviewer: { githubId: 101, login: "aaravm-acme" }, state: "CHANGES_REQUESTED", submittedAt: isoAgo(75) }],
      checkRuns: [{ name: "ci/unit-tests", status: "completed", conclusion: "failure" }]
    }),
    makePr(3, {
      number: 143,
      title: "Add cursor pagination to developer profile timeline",
      state: "open",
      author: { githubId: 102, login: "sarak-acme", memberLinked: true },
      createdAt: isoAgo(30),
      updatedAt: isoAgo(3),
      ageDays: 1,
      ciStatus: "PASSING",
      reviewSummary: { approvals: 1, changesRequested: 0, comments: 0, reviewers: ["aaravm-acme"] },
      reviews: [{ reviewer: { githubId: 101, login: "aaravm-acme" }, state: "APPROVED", submittedAt: isoAgo(4) }]
    }),
    makePr(4, {
      number: 144,
      title: "WIP: Experiment with WebSocket live updates",
      state: "open",
      draft: true,
      author: { githubId: 105, login: "priyan-acme", memberLinked: true },
      createdAt: isoAgo(48),
      updatedAt: isoAgo(10),
      ageDays: 2,
      ciStatus: "PENDING",
      checkRuns: [{ name: "ci/lint", status: "in_progress", conclusion: null }]
    }),
    makePr(5, {
      number: 145,
      title: "Fix lockfile filter for pnpm workspaces",
      state: "merged",
      author: { githubId: 102, login: "sarak-acme", memberLinked: true },
      createdAt: isoAgo(50),
      updatedAt: isoAgo(6),
      mergedAt: isoAgo(6),
      ageDays: 2,
      ciStatus: "PASSING",
      reviewSummary: { approvals: 2, changesRequested: 0, comments: 0, reviewers: ["aaravm-acme", "arjunp-acme"] }
    }),
    makePr(6, {
      number: 146,
      title: "Update dashboard chart accessibility labels",
      state: "merged",
      author: { githubId: 105, login: "priyan-acme", memberLinked: true },
      createdAt: isoAgo(70),
      updatedAt: isoAgo(20),
      mergedAt: isoAgo(20),
      ageDays: 2,
      ciStatus: "PASSING",
      reviewSummary: { approvals: 1, changesRequested: 0, comments: 0, reviewers: ["aaravm-acme"] }
    }),
    makePr(7, {
      number: 147,
      title: "Close legacy v1 metrics endpoint",
      state: "closed",
      author: { githubId: 103, login: "rohand-acme", memberLinked: true },
      createdAt: isoAgo(120),
      updatedAt: isoAgo(40),
      closedAt: isoAgo(40),
      ageDays: 5,
      ciStatus: "NONE"
    }),
    makePr(8, {
      number: 148,
      title: "Add CSP headers for Vercel proxy",
      state: "merged",
      author: { githubId: 105, login: "priyan-acme", memberLinked: true },
      createdAt: isoAgo(36),
      updatedAt: isoAgo(5),
      mergedAt: isoAgo(5),
      ageDays: 1,
      ciStatus: "PASSING",
      reviewSummary: { approvals: 1, changesRequested: 0, comments: 0, reviewers: ["aaravm-acme"] }
    }),
    makePr(9, {
      number: 149,
      title: "Document webhook retry schedule in DECISIONS.md",
      state: "merged",
      author: { githubId: 106, login: "ext-contrib", memberLinked: false },
      createdAt: isoAgo(60),
      updatedAt: isoAgo(12),
      mergedAt: isoAgo(12),
      ageDays: 2,
      ciStatus: "PASSING",
      reviewSummary: { approvals: 1, changesRequested: 0, comments: 0, reviewers: ["aaravm-acme"] }
    }),
    makePr(10, {
      number: 150,
      title: "Optimize backfill rate-limit guard",
      state: "open",
      author: { githubId: 101, login: "aaravm-acme", memberLinked: true },
      createdAt: isoAgo(18),
      updatedAt: isoAgo(2),
      ageDays: 0,
      ciStatus: "PASSING",
      reviewSummary: { approvals: 0, changesRequested: 0, comments: 1, reviewers: ["arjunp-acme"] }
    }),
    makePr(11, {
      number: 151,
      title: "Add empty-repo 409 handling to backfill",
      state: "merged",
      author: { githubId: 104, login: "arjunp-acme", memberLinked: true },
      createdAt: isoAgo(90),
      updatedAt: isoAgo(30),
      mergedAt: isoAgo(30),
      ageDays: 3,
      ciStatus: "PASSING"
    }),
    makePr(12, {
      number: 152,
      title: "Improve mobile sidebar drawer animations",
      state: "open",
      author: { githubId: 105, login: "priyan-acme", memberLinked: true },
      createdAt: isoAgo(14),
      updatedAt: isoAgo(1),
      ageDays: 0,
      ciStatus: "FAILING",
      checkRuns: [{ name: "ui/playwright", status: "completed", conclusion: "failure" }]
    }),
    makePr(13, {
      number: 153,
      title: "Deprecate old session cookie fallback",
      state: "closed",
      author: { githubId: 102, login: "sarak-acme", memberLinked: true },
      createdAt: isoAgo(100),
      updatedAt: isoAgo(55),
      closedAt: isoAgo(55),
      ageDays: 4,
      ciStatus: "PASSING"
    })
  ];

  const flags = [
    {
      rule: "FAILING_CI",
      severity: "HIGH",
      repo: { id: repoWebId, fullName: "acme/web-app" },
      subject: { type: "PR", key: `pr:${pullRequests[1].id}`, label: `#142 ${pullRequests[1].title}` },
      since: isoAgo(8),
      detail: "Latest check ci/unit-tests failed",
      pr: { id: pullRequests[1].id, number: 142 },
      dismissed: false
    },
    {
      rule: "STALE_REVIEW",
      severity: "HIGH",
      repo: { id: repoApiId, fullName: "acme/api-server" },
      subject: { type: "PR", key: `pr:${pullRequests[0].id}`, label: `#141 ${pullRequests[0].title}` },
      since: isoAgo(72),
      detail: "Awaiting first review for 3 days",
      pr: { id: pullRequests[0].id, number: 141 },
      dismissed: false
    },
    {
      rule: "LARGE_PR",
      severity: "LOW",
      repo: { id: repoApiId, fullName: "acme/api-server" },
      subject: { type: "PR", key: `pr:${pullRequests[0].id}`, label: `#141 ${pullRequests[0].title}` },
      since: isoAgo(96),
      detail: "1060 lines changed (threshold 800)",
      pr: { id: pullRequests[0].id, number: 141 },
      dismissed: false
    },
    {
      rule: "CHANGES_REQUESTED_STALE",
      severity: "MEDIUM",
      repo: { id: repoWebId, fullName: "acme/web-app" },
      subject: { type: "PR", key: `pr:${pullRequests[1].id}`, label: `#142 ${pullRequests[1].title}` },
      since: isoAgo(75),
      detail: "Changes requested 3 days ago with no new commits",
      pr: { id: pullRequests[1].id, number: 142 },
      dismissed: false
    },
    {
      rule: "QUIET_CONTRIBUTOR",
      severity: "LOW",
      repo: { id: repoApiId, fullName: "acme/api-server" },
      subject: { type: "CONTRIBUTOR", key: "contributor:103", label: "Rohan Das (@rohand-acme)" },
      since: isoAgo(96),
      detail: "No GitHub activity for 4 days",
      pr: null,
      dismissed: false
    },
    {
      rule: "REVIEW_BOTTLENECK",
      severity: "MEDIUM",
      repo: { id: repoApiId, fullName: "acme/api-server" },
      subject: { type: "CONTRIBUTOR", key: "bottleneck:101", label: "Aarav Mehta (@aaravm-acme)" },
      since: isoAgo(24),
      detail: "Aarav Mehta gave 68% of reviews in the last 14 days",
      pr: null,
      dismissed: false
    }
  ];

  const activity = [
    { type: "pr_opened", occurredAt: isoAgo(1), repo: { id: repoWebId, fullName: "acme/web-app" }, actor: { githubId: 105, login: "priyan-acme" }, title: pullRequests[11].title, pr: { id: pullRequests[11].id, number: 152 }, refSha: null },
    { type: "pr_opened", occurredAt: isoAgo(2), repo: { id: repoApiId, fullName: "acme/api-server" }, actor: { githubId: 101, login: "aaravm-acme" }, title: pullRequests[9].title, pr: { id: pullRequests[9].id, number: 150 }, refSha: null },
    { type: "review", occurredAt: isoAgo(4), repo: { id: repoApiId, fullName: "acme/api-server" }, actor: { githubId: 101, login: "aaravm-acme" }, title: "APPROVED #143", pr: { id: pullRequests[2].id, number: 143 }, refSha: null },
    { type: "pr_merged", occurredAt: isoAgo(5), repo: { id: repoWebId, fullName: "acme/web-app" }, actor: { githubId: 105, login: "priyan-acme" }, title: pullRequests[7].title, pr: { id: pullRequests[7].id, number: 148 }, refSha: null },
    { type: "pr_merged", occurredAt: isoAgo(6), repo: { id: repoApiId, fullName: "acme/api-server" }, actor: { githubId: 102, login: "sarak-acme" }, title: pullRequests[4].title, pr: { id: pullRequests[4].id, number: 145 }, refSha: null },
    { type: "commit", occurredAt: isoAgo(7), repo: { id: repoApiId, fullName: "acme/api-server" }, actor: { githubId: 102, login: "sarak-acme" }, title: "Guard invite acceptance with conditional update", pr: { id: pullRequests[0].id, number: 141 }, refSha: "a1b2c01" },
    { type: "pr_merged", occurredAt: isoAgo(12), repo: { id: repoWebId, fullName: "acme/web-app" }, actor: { githubId: 106, login: "ext-contrib" }, title: pullRequests[8].title, pr: { id: pullRequests[8].id, number: 149 }, refSha: null },
    { type: "pr_merged", occurredAt: isoAgo(20), repo: { id: repoWebId, fullName: "acme/web-app" }, actor: { githubId: 105, login: "priyan-acme" }, title: pullRequests[5].title, pr: { id: pullRequests[5].id, number: 146 }, refSha: null },
    { type: "pr_merged", occurredAt: isoAgo(30), repo: { id: repoApiId, fullName: "acme/api-server" }, actor: { githubId: 104, login: "arjunp-acme" }, title: pullRequests[10].title, pr: { id: pullRequests[10].id, number: 151 }, refSha: null },
    { type: "pr_closed", occurredAt: isoAgo(40), repo: { id: repoApiId, fullName: "acme/api-server" }, actor: { githubId: 103, login: "rohand-acme" }, title: pullRequests[6].title, pr: { id: pullRequests[6].id, number: 147 }, refSha: null },
    { type: "pr_closed", occurredAt: isoAgo(55), repo: { id: repoApiId, fullName: "acme/api-server" }, actor: { githubId: 102, login: "sarak-acme" }, title: pullRequests[12].title, pr: { id: pullRequests[12].id, number: 153 }, refSha: null }
  ];

  const mergedPerDay = [
    { date: dayStr(6), count: 1 },
    { date: dayStr(5), count: 0 },
    { date: dayStr(4), count: 2 },
    { date: dayStr(3), count: 1 },
    { date: dayStr(2), count: 3 },
    { date: dayStr(1), count: 2 },
    { date: dayStr(0), count: 2 }
  ];

  const medianFirstReviewHoursPerDay = [
    { date: dayStr(6), hours: 4.5 },
    { date: dayStr(5), hours: 3.2 },
    { date: dayStr(4), hours: 5.1 },
    { date: dayStr(3), hours: 2.8 },
    { date: dayStr(2), hours: 3.9 },
    { date: dayStr(1), hours: 2.1 },
    { date: dayStr(0), hours: 1.8 }
  ];

  return {
    wsMainId,
    wsEmptyId,
    repoApiId,
    repoWebId,
    workspaces: [
      { id: wsMainId, name: "Acme Engineering", createdBy: "m-pm-1", createdAt: isoAgo(720), role: "PM" },
      { id: wsEmptyId, name: "Empty Sandbox", createdBy: "m-pm-1", createdAt: isoAgo(48), role: "PM" }
    ],
    reposByWs: {
      [wsMainId]: [
        { id: repoApiId, githubRepoId: 9001, fullName: "acme/api-server", private: true, defaultBranch: "main", tracked: true },
        { id: repoWebId, githubRepoId: 9002, fullName: "acme/web-app", private: true, defaultBranch: "main", tracked: true },
        { id: "cccc3333-3333-4333-8333-333333333333", githubRepoId: 9003, fullName: "acme/docs-site", private: false, defaultBranch: "main", tracked: false }
      ],
      [wsEmptyId]: []
    },
    contributors,
    pullRequests,
    flags,
    activity,
    mergedPerDay,
    medianFirstReviewHoursPerDay,
    settingsByWs: {
      [wsMainId]: {
        staleReviewDays: 2,
        largePrLines: 800,
        quietDays: 3,
        changesRequestedStaleDays: 3,
        bottleneckSharePercent: 60,
        bottleneckMinReviews: 10,
        bottleneckWindowDays: 14,
        updatedAt: isoAgo(24)
      },
      [wsEmptyId]: {
        staleReviewDays: 2,
        largePrLines: 800,
        quietDays: 3,
        changesRequestedStaleDays: 3,
        bottleneckSharePercent: 60,
        bottleneckMinReviews: 10,
        bottleneckWindowDays: 14,
        updatedAt: null
      }
    },
    installationByWs: {
      [wsMainId]: {
        status: "ACTIVE",
        accountLogin: "acme",
        accountType: "Organization",
        repositorySelection: "selected",
        lastError: null,
        grantedPermissions: { metadata: "read", pull_requests: "read", contents: "read", issues: "read", checks: "read", statuses: "read" },
        requiredPermissions: { metadata: "read", pull_requests: "read", contents: "read", issues: "read", checks: "read", statuses: "read" },
        missingPermissions: [],
        subscribedEvents: ["pull_request", "pull_request_review", "push", "check_run", "issues"],
        requiredEvents: ["pull_request", "pull_request_review", "push", "check_run", "issues"],
        missingEvents: [],
        suspendedAt: null,
        diagnosticsAvailable: true
      }
    },
    backfillByWs: {
      [wsMainId]: {
        id: "bf-job-1",
        workspaceId: wsMainId,
        status: "COMPLETED",
        startedAt: isoAgo(12),
        finishedAt: isoAgo(11.9),
        counts: { prs: 13, reviews: 18, commits: 42, issues: 5, checkRuns: 14, reposProcessed: 2, rateLimitStopped: false, windowDays: 30, windowStart: isoAgo(720), apiCalls: 34, repoErrors: [] },
        errorCode: null
      }
    },
    membersByWs: {
      [wsMainId]: [
        { memberId: "m-pm-1", displayName: "Aarav Mehta", avatarUrl: "https://avatars.githubusercontent.com/u/101?v=4", githubLogin: "aaravm-acme", role: "PM", joinedAt: isoAgo(720) },
        { memberId: "m-dev-2", displayName: "Sara Khan", avatarUrl: "https://avatars.githubusercontent.com/u/102?v=4", githubLogin: "sarak-acme", role: "DEVELOPER", joinedAt: isoAgo(600) },
        { memberId: "m-dev-3", displayName: "Rohan Das", avatarUrl: "https://avatars.githubusercontent.com/u/103?v=4", githubLogin: "rohand-acme", role: "DEVELOPER", joinedAt: isoAgo(500) }
      ],
      [wsEmptyId]: [
        { memberId: "m-pm-1", displayName: "Aarav Mehta", avatarUrl: "https://avatars.githubusercontent.com/u/101?v=4", githubLogin: "aaravm-acme", role: "PM", joinedAt: isoAgo(48) }
      ]
    },
    invitesByWs: {
      [wsMainId]: [
        { id: "inv-1", workspaceId: wsMainId, role: "DEVELOPER", githubLogin: "new-dev", label: "Frontend Contractor", expiresAt: isoAgo(-168), createdAt: isoAgo(2), createdBy: "Aarav Mehta" },
        { id: "inv-2", workspaceId: wsMainId, role: "DEVELOPER", githubLogin: null, label: "Sprint Guest", expiresAt: isoAgo(-72), createdAt: isoAgo(24), createdBy: "Aarav Mehta" }
      ],
      [wsEmptyId]: []
    }
  };
}
