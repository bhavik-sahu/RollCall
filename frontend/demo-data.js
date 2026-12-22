/**
 * Public demo fixtures & in-browser fetch stub for ?demo=1.
 * Fake data only; single source of truth for demo and local dev fixtures.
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
      githubId: 101, login: "aaravm-acme", displayName: "Aarav Mehta",
      avatarUrl: "https://avatars.githubusercontent.com/u/101?v=4", memberLinked: true, role: "PM",
      repos: [{ id: repoApiId, fullName: "acme/api-server" }, { id: repoWebId, fullName: "acme/web-app" }],
      lastActivityAt: isoAgo(1), counts: { prsOpened: 4, prsMerged: 3, reviewsGiven: 11, commits: 18, openPrs: 1 }, daysSinceLastActivity: 0
    },
    {
      githubId: 102, login: "sarak-acme", displayName: "Sara Khan",
      avatarUrl: "https://avatars.githubusercontent.com/u/102?v=4", memberLinked: true, role: "DEVELOPER",
      repos: [{ id: repoApiId, fullName: "acme/api-server" }],
      lastActivityAt: isoAgo(2), counts: { prsOpened: 5, prsMerged: 2, reviewsGiven: 4, commits: 22, openPrs: 3 }, daysSinceLastActivity: 0
    },
    {
      githubId: 103, login: "rohand-acme", displayName: "Rohan Das",
      avatarUrl: "https://avatars.githubusercontent.com/u/103?v=4", memberLinked: true, role: "DEVELOPER",
      repos: [{ id: repoApiId, fullName: "acme/api-server" }],
      lastActivityAt: isoAgo(96), counts: { prsOpened: 1, prsMerged: 0, reviewsGiven: 1, commits: 3, openPrs: 1 }, daysSinceLastActivity: 4
    },
    {
      githubId: 104, login: "arjunp-acme", displayName: "Arjun Patel",
      avatarUrl: "https://avatars.githubusercontent.com/u/104?v=4", memberLinked: true, role: "DEVELOPER",
      repos: [{ id: repoApiId, fullName: "acme/api-server" }, { id: repoWebId, fullName: "acme/web-app" }],
      lastActivityAt: isoAgo(4), counts: { prsOpened: 3, prsMerged: 2, reviewsGiven: 5, commits: 14, openPrs: 1 }, daysSinceLastActivity: 0
    },
    {
      githubId: 105, login: "priyan-acme", displayName: "Priya Nair",
      avatarUrl: "https://avatars.githubusercontent.com/u/105?v=4", memberLinked: true, role: "DEVELOPER",
      repos: [{ id: repoWebId, fullName: "acme/web-app" }],
      lastActivityAt: isoAgo(5), counts: { prsOpened: 3, prsMerged: 2, reviewsGiven: 6, commits: 16, openPrs: 1 }, daysSinceLastActivity: 0
    },
    {
      githubId: 106, login: "ext-contrib", displayName: "ext-contrib",
      avatarUrl: null, memberLinked: false, role: null,
      repos: [{ id: repoWebId, fullName: "acme/web-app" }],
      lastActivityAt: isoAgo(12), counts: { prsOpened: 1, prsMerged: 1, reviewsGiven: 0, commits: 4, openPrs: 0 }, daysSinceLastActivity: 0
    }
  ];

  const makePr = (idx, overrides) => ({
    id: `pr-uuid-${String(idx).padStart(4, "0")}`,
    repo: idx % 2 === 0 ? { id: repoWebId, fullName: "acme/web-app" } : { id: repoApiId, fullName: "acme/api-server" },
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
    commits: [{ shortSha: `a1b2c${idx}`, sha: `a1b2c${idx}000000000000000000000000000000000`, subject: `Implement change ${140 + idx}`, author: { githubId: 102, login: "sarak-acme" }, committedAt: isoAgo(4 + idx) }],
    checkRuns: [{ name: "build-and-test", status: "completed", conclusion: "success" }],
    ...overrides
  });

  const pullRequests = [
    makePr(1, { number: 141, title: "Enforce tenant isolation on workspace invites", additions: 940, deletions: 120, changedFiles: 14, createdAt: isoAgo(96), updatedAt: isoAgo(72), ageDays: 4 }),
    makePr(2, { number: 142, title: "Refactor JWT parser & RS256 key rotation", author: { githubId: 104, login: "arjunp-acme", memberLinked: true }, createdAt: isoAgo(80), updatedAt: isoAgo(8), ageDays: 3, ciStatus: "FAILING", reviewSummary: { approvals: 0, changesRequested: 1, comments: 1, reviewers: ["aaravm-acme"] }, reviews: [{ reviewer: { githubId: 101, login: "aaravm-acme" }, state: "CHANGES_REQUESTED", submittedAt: isoAgo(75) }], checkRuns: [{ name: "ci/unit-tests", status: "completed", conclusion: "failure" }] }),
    makePr(3, { number: 143, title: "Add cursor pagination to developer profile timeline", reviewSummary: { approvals: 1, changesRequested: 0, comments: 0, reviewers: ["aaravm-acme"] }, reviews: [{ reviewer: { githubId: 101, login: "aaravm-acme" }, state: "APPROVED", submittedAt: isoAgo(4) }] }),
    makePr(4, { number: 144, title: "WIP: Experiment with WebSocket live updates", draft: true, author: { githubId: 105, login: "priyan-acme", memberLinked: true }, ciStatus: "PENDING", checkRuns: [{ name: "ci/lint", status: "in_progress", conclusion: null }] }),
    makePr(5, { number: 145, title: "Fix lockfile filter for pnpm workspaces", state: "merged", mergedAt: isoAgo(6), reviewSummary: { approvals: 2, changesRequested: 0, comments: 0, reviewers: ["aaravm-acme", "arjunp-acme"] } }),
    makePr(6, { number: 146, title: "Update dashboard chart accessibility labels", state: "merged", author: { githubId: 105, login: "priyan-acme", memberLinked: true }, mergedAt: isoAgo(20), reviewSummary: { approvals: 1, changesRequested: 0, comments: 0, reviewers: ["aaravm-acme"] } }),
    makePr(7, { number: 147, title: "Close legacy v1 metrics endpoint", state: "closed", author: { githubId: 103, login: "rohand-acme", memberLinked: true }, closedAt: isoAgo(40), ciStatus: "NONE" }),
    makePr(8, { number: 148, title: "Add CSP headers for Vercel proxy", state: "merged", author: { githubId: 105, login: "priyan-acme", memberLinked: true }, mergedAt: isoAgo(5), reviewSummary: { approvals: 1, changesRequested: 0, comments: 0, reviewers: ["aaravm-acme"] } }),
    makePr(9, { number: 149, title: "Document webhook retry schedule in DECISIONS.md", state: "merged", author: { githubId: 106, login: "ext-contrib", memberLinked: false }, mergedAt: isoAgo(12), reviewSummary: { approvals: 1, changesRequested: 0, comments: 0, reviewers: ["aaravm-acme"] } }),
    makePr(10, { number: 150, title: "Optimize backfill rate-limit guard", author: { githubId: 101, login: "aaravm-acme", memberLinked: true }, reviewSummary: { approvals: 0, changesRequested: 0, comments: 1, reviewers: ["arjunp-acme"] } }),
    makePr(11, { number: 151, title: "Add empty-repo 409 handling to backfill", state: "merged", author: { githubId: 104, login: "arjunp-acme", memberLinked: true }, mergedAt: isoAgo(30) }),
    makePr(12, { number: 152, title: "Improve mobile sidebar drawer animations", author: { githubId: 105, login: "priyan-acme", memberLinked: true }, ciStatus: "FAILING", checkRuns: [{ name: "ui/playwright", status: "completed", conclusion: "failure" }] }),
    makePr(13, { number: 153, title: "Deprecate old session cookie fallback", state: "closed", closedAt: isoAgo(55) })
  ];

  const flags = [
    { rule: "FAILING_CI", severity: "HIGH", repo: { id: repoWebId, fullName: "acme/web-app" }, subject: { type: "PR", key: `pr:${pullRequests[1].id}`, label: `#142 ${pullRequests[1].title}` }, since: isoAgo(8), detail: "Latest check ci/unit-tests failed", pr: { id: pullRequests[1].id, number: 142 }, dismissed: false },
    { rule: "STALE_REVIEW", severity: "HIGH", repo: { id: repoApiId, fullName: "acme/api-server" }, subject: { type: "PR", key: `pr:${pullRequests[0].id}`, label: `#141 ${pullRequests[0].title}` }, since: isoAgo(72), detail: "Awaiting first review for 3 days", pr: { id: pullRequests[0].id, number: 141 }, dismissed: false },
    { rule: "LARGE_PR", severity: "LOW", repo: { id: repoApiId, fullName: "acme/api-server" }, subject: { type: "PR", key: `pr:${pullRequests[0].id}`, label: `#141 ${pullRequests[0].title}` }, since: isoAgo(96), detail: "1060 lines changed (threshold 800)", pr: { id: pullRequests[0].id, number: 141 }, dismissed: false },
    { rule: "CHANGES_REQUESTED_STALE", severity: "MEDIUM", repo: { id: repoWebId, fullName: "acme/web-app" }, subject: { type: "PR", key: `pr:${pullRequests[1].id}`, label: `#142 ${pullRequests[1].title}` }, since: isoAgo(75), detail: "Changes requested 3 days ago with no new commits", pr: { id: pullRequests[1].id, number: 142 }, dismissed: false },
    { rule: "QUIET_CONTRIBUTOR", severity: "LOW", repo: { id: repoApiId, fullName: "acme/api-server" }, subject: { type: "CONTRIBUTOR", key: "contributor:103", label: "Rohan Das (@rohand-acme)" }, since: isoAgo(96), detail: "No GitHub activity for 4 days", pr: null, dismissed: false },
    { rule: "REVIEW_BOTTLENECK", severity: "MEDIUM", repo: { id: repoApiId, fullName: "acme/api-server" }, subject: { type: "CONTRIBUTOR", key: "bottleneck:101", label: "Aarav Mehta (@aaravm-acme)" }, since: isoAgo(24), detail: "Aarav Mehta gave 68% of reviews in the last 14 days", pr: null, dismissed: false }
  ];

  const activity = [
    { type: "pr_opened", occurredAt: isoAgo(1), repo: { id: repoWebId, fullName: "acme/web-app" }, actor: { githubId: 105, login: "priyan-acme" }, title: pullRequests[11].title, pr: { id: pullRequests[11].id, number: 152 }, refSha: null },
    { type: "pr_opened", occurredAt: isoAgo(2), repo: { id: repoApiId, fullName: "acme/api-server" }, actor: { githubId: 101, login: "aaravm-acme" }, title: pullRequests[9].title, pr: { id: pullRequests[9].id, number: 150 }, refSha: null },
    { type: "review", occurredAt: isoAgo(4), repo: { id: repoApiId, fullName: "acme/api-server" }, actor: { githubId: 101, login: "aaravm-acme" }, title: "APPROVED #143", pr: { id: pullRequests[2].id, number: 143 }, refSha: null },
    { type: "pr_merged", occurredAt: isoAgo(5), repo: { id: repoWebId, fullName: "acme/web-app" }, actor: { githubId: 105, login: "priyan-acme" }, title: pullRequests[7].title, pr: { id: pullRequests[7].id, number: 148 }, refSha: null },
    { type: "pr_merged", occurredAt: isoAgo(6), repo: { id: repoApiId, fullName: "acme/api-server" }, actor: { githubId: 102, login: "sarak-acme" }, title: pullRequests[4].title, pr: { id: pullRequests[4].id, number: 145 }, refSha: null },
    { type: "commit", occurredAt: isoAgo(7), repo: { id: repoApiId, fullName: "acme/api-server" }, actor: { githubId: 102, login: "sarak-acme" }, title: "Guard invite acceptance with conditional update", pr: { id: pullRequests[0].id, number: 141 }, refSha: "a1b2c01" }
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
    mergedPerDay: [
      { date: dayStr(6), count: 1 }, { date: dayStr(5), count: 0 }, { date: dayStr(4), count: 2 },
      { date: dayStr(3), count: 1 }, { date: dayStr(2), count: 3 }, { date: dayStr(1), count: 2 }, { date: dayStr(0), count: 2 }
    ],
    medianFirstReviewHoursPerDay: [
      { date: dayStr(6), hours: 4.5 }, { date: dayStr(5), hours: 3.2 }, { date: dayStr(4), hours: 5.1 },
      { date: dayStr(3), hours: 2.8 }, { date: dayStr(2), hours: 3.9 }, { date: dayStr(1), hours: 2.1 }, { date: dayStr(0), hours: 1.8 }
    ],
    settingsByWs: {
      [wsMainId]: { staleReviewDays: 2, largePrLines: 800, quietDays: 3, changesRequestedStaleDays: 3, bottleneckSharePercent: 60, bottleneckMinReviews: 10, bottleneckWindowDays: 14, updatedAt: isoAgo(24) },
      [wsEmptyId]: { staleReviewDays: 2, largePrLines: 800, quietDays: 3, changesRequestedStaleDays: 3, bottleneckSharePercent: 60, bottleneckMinReviews: 10, bottleneckWindowDays: 14, updatedAt: null }
    },
    installationByWs: {
      [wsMainId]: {
        status: "ACTIVE", accountLogin: "acme", accountType: "Organization", repositorySelection: "selected", lastError: null,
        grantedPermissions: { metadata: "read", pull_requests: "read", contents: "read", issues: "read", checks: "read", statuses: "read" },
        requiredPermissions: { metadata: "read", pull_requests: "read", contents: "read", issues: "read", checks: "read", statuses: "read" },
        missingPermissions: [], subscribedEvents: ["pull_request", "pull_request_review", "push", "check_run", "issues"],
        requiredEvents: ["pull_request", "pull_request_review", "push", "check_run", "issues"], missingEvents: [],
        suspendedAt: null, diagnosticsAvailable: true
      }
    },
    backfillByWs: {
      [wsMainId]: { id: "bf-job-1", workspaceId: wsMainId, status: "COMPLETED", startedAt: isoAgo(12), finishedAt: isoAgo(11.9), counts: { prs: 13, reviews: 18, commits: 42, issues: 5, checkRuns: 14, reposProcessed: 2, rateLimitStopped: false, windowDays: 30, windowStart: isoAgo(720), apiCalls: 34, repoErrors: [] }, errorCode: null }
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

export function createDemoFetch(initialRole = "PM") {
  const store = createInitialStore();
  let role = initialRole === "DEVELOPER" ? "DEVELOPER" : "PM";

  const jsonRes = (status, data) => new Response(data === null ? null : JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json" }
  });

  function setRole(nextRole) {
    role = nextRole === "DEVELOPER" ? "DEVELOPER" : "PM";
  }

  async function demoFetch(rawUrl, init = {}) {
    const url = new URL(rawUrl, "https://demo.rollcall.local");
    const method = (init.method || "GET").toUpperCase();
    const pathname = url.pathname;
    const body = init.body ? JSON.parse(init.body) : {};
    const isDev = role === "DEVELOPER";
    const devLogin = "sarak-acme";

    if (pathname === "/api/me") {
      return jsonRes(200, isDev ? {
        id: "m-dev-2", displayName: "Sara Khan", avatarUrl: "https://avatars.githubusercontent.com/u/102?v=4",
        primaryEmail: null, githubLogin: devLogin,
        workspaces: store.workspaces.map((w) => ({ workspaceId: w.id, workspaceName: w.name, role: "DEVELOPER" }))
      } : {
        id: "m-pm-1", displayName: "Aarav Mehta", avatarUrl: "https://avatars.githubusercontent.com/u/101?v=4",
        primaryEmail: null, githubLogin: "aaravm-acme",
        workspaces: store.workspaces.map((w) => ({ workspaceId: w.id, workspaceName: w.name, role: w.role }))
      });
    }
    if (pathname === "/api/logout" && method === "POST") return jsonRes(200, { status: "logged_out" });

    const wsMatch = pathname.match(/^\/api\/workspaces\/([^/]+)(\/.*)?$/);
    if (!wsMatch) return jsonRes(404, { error: "NOT_FOUND", message: "Not found" });
    const wsId = wsMatch[1];
    const subPath = wsMatch[2] || "";
    const isEmpty = wsId !== store.wsMainId;
    const repoParam = url.searchParams.get("repo");
    const scopedPrs = isEmpty ? [] : store.pullRequests
      .filter((p) => (!repoParam || p.repo.id === repoParam))
      .filter((p) => (!isDev || p.author.login === devLogin));

    if (subPath === "/repos") return jsonRes(200, (store.reposByWs[wsId] || []).filter((r) => r.tracked).map((r) => ({ id: r.id, fullName: r.fullName })));
    if (subPath === "/repos/summary") {
      if (isDev) return jsonRes(403, { error: "FORBIDDEN", message: "Insufficient permissions" });
      if (isEmpty) return jsonRes(200, []);
      return jsonRes(200, (store.reposByWs[wsId] || []).filter((r) => r.tracked && (!repoParam || r.id === repoParam)).map((r) => {
        const prs = store.pullRequests.filter((p) => p.repo.id === r.id);
        return {
          id: r.id, fullName: r.fullName,
          openPrs: prs.filter((p) => p.state === "open").length,
          mergedInRange: prs.filter((p) => p.state === "merged").length,
          waitingForReview: prs.filter((p) => p.state === "open" && !p.draft && p.reviewSummary.reviewers.length === 0).length,
          failingCi: prs.filter((p) => p.state === "open" && p.ciStatus === "FAILING").length,
          contributorsCount: store.contributors.filter((c) => c.repos.some((cr) => cr.id === r.id)).length
        };
      }));
    }
    if (subPath === "/summary") {
      if (isEmpty) return jsonRes(200, { mergedInRange: 0, openPrs: 0, waitingForReview: 0, medianReviewTurnaroundHours: null, mergedPerDay: [], medianFirstReviewHoursPerDay: [], statusDistribution: {} });
      return jsonRes(200, {
        mergedInRange: scopedPrs.filter((p) => p.state === "merged").length,
        openPrs: scopedPrs.filter((p) => p.state === "open").length,
        waitingForReview: scopedPrs.filter((p) => p.state === "open" && !p.draft && p.reviewSummary.reviewers.length === 0).length,
        medianReviewTurnaroundHours: 3.2,
        mergedPerDay: store.mergedPerDay,
        medianFirstReviewHoursPerDay: store.medianFirstReviewHoursPerDay,
        statusDistribution: {
          open: scopedPrs.filter((p) => p.state === "open" && !p.draft && p.reviewSummary.reviewers.length === 0).length,
          inReview: scopedPrs.filter((p) => p.state === "open" && !p.draft && p.reviewSummary.comments > 0).length,
          approved: scopedPrs.filter((p) => p.state === "open" && p.reviewSummary.approvals > 0).length,
          changesRequested: scopedPrs.filter((p) => p.state === "open" && p.reviewSummary.changesRequested > 0).length,
          draft: scopedPrs.filter((p) => p.state === "open" && p.draft).length,
          merged: scopedPrs.filter((p) => p.state === "merged").length,
          closed: scopedPrs.filter((p) => p.state === "closed").length
        }
      });
    }
    if (subPath === "/flags") {
      const items = isEmpty ? [] : store.flags
        .filter((f) => (!repoParam || f.repo.id === repoParam))
        .filter((f) => !f.dismissed)
        .filter((f) => (!isDev || (f.pr && scopedPrs.some((p) => p.id === f.pr.id))));
      return jsonRes(200, { items, nextCursor: null });
    }
    if (subPath === "/flags/dismiss") {
      if (isDev) return jsonRes(403, { error: "FORBIDDEN", message: "Insufficient permissions" });
      const target = store.flags.find((f) => f.rule === body.rule && f.subject.key === body.subjectKey);
      if (target) target.dismissed = method === "POST";
      return jsonRes(200, { status: method === "POST" ? "DISMISSED" : "RESTORED" });
    }
    if (subPath === "/standup") {
      if (isEmpty) return jsonRes(200, { repos: [] });
      const repos = (store.reposByWs[wsId] || []).filter((r) => r.tracked && (!repoParam || r.id === repoParam)).map((r) => {
        const peopleMap = new Map();
        for (const p of scopedPrs.filter((x) => x.repo.id === r.id)) {
          if (!peopleMap.has(p.author.login)) {
            const c = store.contributors.find((x) => x.login === p.author.login);
            peopleMap.set(p.author.login, { githubId: p.author.githubId, login: p.author.login, displayName: c?.displayName || p.author.login, shipped: [], inProgress: [], blockers: [] });
          }
          const e = peopleMap.get(p.author.login);
          if (p.state === "merged") e.shipped.push({ pr: { id: p.id, number: p.number }, title: p.title });
          else if (p.state === "open") e.inProgress.push({ pr: { id: p.id, number: p.number }, title: p.title });
          for (const f of store.flags.filter((fl) => !fl.dismissed && fl.pr?.id === p.id)) {
            e.blockers.push({ rule: f.rule, severity: f.severity, detail: f.detail, pr: f.pr, title: p.title });
          }
        }
        return { id: r.id, fullName: r.fullName, people: [...peopleMap.values()] };
      });
      return jsonRes(200, { repos });
    }
    if (subPath === "/activity") {
      const items = isEmpty ? [] : store.activity.filter((a) => (!repoParam || a.repo.id === repoParam)).filter((a) => (!isDev || a.actor.login === devLogin));
      return jsonRes(200, { items, nextCursor: null });
    }
    const scopeContributor = (c) => {
      if (!repoParam) return c;
      const prs = store.pullRequests.filter((p) => p.repo.id === repoParam);
      const authored = prs.filter((p) => p.author.githubId === c.githubId);
      const reviewsGiven = prs.reduce((n, p) => n + (p.reviews || []).filter((r) => r.reviewer.githubId === c.githubId).length, 0);
      const commits = store.activity.filter((a) => a.repo.id === repoParam && a.actor.githubId === c.githubId && a.type === "commit").length;
      return {
        ...c,
        repos: c.repos.filter((r) => r.id === repoParam),
        counts: {
          prsOpened: authored.length,
          prsMerged: authored.filter((p) => p.state === "merged").length,
          reviewsGiven,
          commits,
          openPrs: authored.filter((p) => p.state === "open").length
        }
      };
    };
    if (subPath === "/team") {
      const list = isEmpty ? [] : store.contributors
        .filter((c) => (!repoParam || c.repos.some((r) => r.id === repoParam)))
        .map(scopeContributor);
      return jsonRes(200, isDev ? list.map((c) => ({ githubId: c.githubId, login: c.login, displayName: c.displayName, avatarUrl: c.avatarUrl, repos: c.repos })) : list);
    }
    const devMatch = subPath.match(/^\/developers\/(\d+)\/profile$/);
    if (devMatch) {
      const ghId = Number(devMatch[1]);
      const c = store.contributors.find((x) => x.githubId === ghId);
      if (!c) return jsonRes(404, { error: "NOT_FOUND", message: "Not found" });
      const scopedHeader = scopeContributor(c);
      const scopedTimeline = store.activity.filter((a) => a.actor.githubId === ghId && (!repoParam || a.repo.id === repoParam));
      const scopedUserPrs = store.pullRequests.filter((p) => p.author.githubId === ghId && (!repoParam || p.repo.id === repoParam));
      const scopedReviews = store.pullRequests
        .filter((p) => !repoParam || p.repo.id === repoParam)
        .flatMap((p) => (p.reviews || []).filter((r) => r.reviewer.githubId === ghId).map((r) => ({
          id: `rev-${p.number}-${r.reviewer.githubId}`,
          repo: p.repo,
          pr: { id: p.id, number: p.number },
          prTitle: p.title,
          state: r.state,
          submittedAt: r.submittedAt
        })));
      return jsonRes(200, {
        header: scopedHeader,
        timeline: { items: scopedTimeline, nextCursor: null },
        pullRequests: { items: scopedUserPrs, nextCursor: null },
        reviews: { items: scopedReviews, nextCursor: null }
      });
    }
    if (subPath === "/pull-requests") {
      const state = url.searchParams.get("state");
      const q = (url.searchParams.get("q") || "").toLowerCase();
      const filtered = scopedPrs
        .filter((p) => (!state || state === "all" ? true : (state === "draft" ? (p.state === "open" && p.draft) : p.state === state)))
        .filter((p) => (!q || p.title.toLowerCase().includes(q) || String(p.number).includes(q) || p.headRef.toLowerCase().includes(q)));
      return jsonRes(200, { items: filtered, nextCursor: null });
    }
    const prDetail = subPath.match(/^\/pull-requests\/([^/]+)$/);
    if (prDetail) {
      const pr = scopedPrs.find((p) => p.id === prDetail[1]);
      return pr ? jsonRes(200, pr) : jsonRes(404, { error: "NOT_FOUND", message: "Not found" });
    }
    if (subPath === "/settings") {
      if (method === "PATCH") store.settingsByWs[wsId] = { ...store.settingsByWs[wsId], ...body };
      return jsonRes(200, store.settingsByWs[wsId]);
    }
    if (subPath === "/github/installation") return store.installationByWs[wsId] ? jsonRes(200, store.installationByWs[wsId]) : jsonRes(404, { error: "NOT_FOUND", message: "Not found" });
    if (subPath === "/github/repos/available") return jsonRes(200, store.reposByWs[wsId] || []);
    if (subPath === "/ingest/status") return jsonRes(200, { webhookEventsByStatus: { PROCESSED: 48 }, trackedRepos: [], latestBackfillJob: store.backfillByWs[wsId] || null, warnings: [] });
    if (subPath === "/members") return jsonRes(200, store.membersByWs[wsId] || []);
    if (subPath === "/invites") {
      if (method === "POST") {
        const created = { id: `inv-${Date.now()}`, workspaceId: wsId, role: body.role || "DEVELOPER", githubLogin: body.githubLogin || null, label: body.label || null, expiresAt: new Date(Date.now() + 7 * 86400_000).toISOString(), acceptUrl: `https://demo.rollcall.local/#/invite/demo-tok` };
        (store.invitesByWs[wsId] ||= []).push({ ...created, createdAt: new Date().toISOString(), createdBy: "Aarav Mehta" });
        return jsonRes(201, created);
      }
      return jsonRes(200, store.invitesByWs[wsId] || []);
    }
    return jsonRes(200, {});
  }

  return { fetch: demoFetch, setRole };
}
