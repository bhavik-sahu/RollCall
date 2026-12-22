/**
 * Local development mock API + static server for RollCall.
 * Run with: node frontend/dev/mock-api.js
 * Open:     http://localhost:3000  (or http://localhost:3000/?role=developer)
 */
import http from "node:http";
import fs from "node:fs";
import path from "node:path";
import crypto from "node:crypto";
import { createInitialStore } from "./fixtures.js";

const PORT = Number(process.env.PORT || 3000);
const FRONTEND_DIR = path.resolve(import.meta.dirname, "..");
const store = createInitialStore();

const MIME = {
  ".html": "text/html; charset=utf-8",
  ".js": "application/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".svg": "image/svg+xml",
  ".png": "image/png",
  ".ico": "image/x-icon"
};

function parseCookies(req) {
  const out = {};
  const raw = req.headers.cookie || "";
  for (const part of raw.split(";")) {
    const idx = part.indexOf("=");
    if (idx > 0) {
      out[part.slice(0, idx).trim()] = decodeURIComponent(part.slice(idx + 1).trim());
    }
  }
  return out;
}

function getRole(req, url) {
  const qRole = url.searchParams.get("role");
  if (qRole === "pm" || qRole === "developer") return qRole.toUpperCase();
  const cookies = parseCookies(req);
  if (cookies.rollcall_dev_role === "DEVELOPER") return "DEVELOPER";
  return "PM";
}

function sendJson(res, status, data, extraHeaders = {}) {
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    ...extraHeaders
  });
  res.end(JSON.stringify(data));
}

function readJsonBody(req) {
  return new Promise((resolve) => {
    let raw = "";
    req.on("data", (chunk) => { raw += chunk; });
    req.on("end", () => {
      if (!raw) return resolve({});
      try { resolve(JSON.parse(raw)); } catch { resolve({}); }
    });
  });
}

function paginate(items, url) {
  const limit = Math.min(Math.max(Number(url.searchParams.get("limit") || 25), 1), 100);
  const cursor = url.searchParams.get("cursor");
  const startIdx = cursor ? Number(Buffer.from(cursor, "base64url").toString("utf8")) || 0 : 0;
  const slice = items.slice(startIdx, startIdx + limit);
  const nextIdx = startIdx + slice.length;
  const nextCursor = nextIdx < items.length ? Buffer.from(String(nextIdx), "utf8").toString("base64url") : null;
  return { items: slice, nextCursor };
}

function handleApi(req, res, url) {
  const method = req.method.toUpperCase();
  const pathname = url.pathname;
  const cookies = parseCookies(req);
  const role = getRole(req, url);

  if (method !== "GET" && method !== "HEAD" && method !== "OPTIONS") {
    const headerToken = req.headers["x-xsrf-token"];
    if (cookies["XSRF-TOKEN"] && headerToken !== cookies["XSRF-TOKEN"]) {
      return sendJson(res, 403, { error: "FORBIDDEN", message: "Invalid CSRF token" });
    }
  }

  if (pathname === "/api/ping") {
    return sendJson(res, 200, { status: "ok", time: new Date().toISOString() });
  }

  if (pathname === "/api/me") {
    const isDev = role === "DEVELOPER";
    const xsrfHeader = cookies["XSRF-TOKEN"]
      ? {}
      : { "Set-Cookie": "XSRF-TOKEN=dev-xsrf-token; Path=/; SameSite=Lax" };
    return sendJson(res, 200, isDev ? {
      id: "m-dev-2",
      displayName: "Sara Khan",
      avatarUrl: "https://avatars.githubusercontent.com/u/102?v=4",
      primaryEmail: null,
      githubLogin: "sarak-acme",
      workspaces: store.workspaces.map((w) => ({ workspaceId: w.id, workspaceName: w.name, role: "DEVELOPER" }))
    } : {
      id: "m-pm-1",
      displayName: "Aarav Mehta",
      avatarUrl: "https://avatars.githubusercontent.com/u/101?v=4",
      primaryEmail: null,
      githubLogin: "aaravm-acme",
      workspaces: store.workspaces.map((w) => ({ workspaceId: w.id, workspaceName: w.name, role: w.role }))
    }, xsrfHeader);
  }

  if (pathname === "/api/logout" && method === "POST") {
    return sendJson(res, 200, { status: "logged_out" });
  }

  if (pathname === "/api/workspaces" && method === "POST") {
    return readJsonBody(req).then((body) => {
      const id = crypto.randomUUID();
      const ws = { id, name: body.name || "New Workspace", createdBy: "m-pm-1", createdAt: new Date().toISOString(), role: "PM" };
      store.workspaces.push(ws);
      store.reposByWs[id] = [];
      store.settingsByWs[id] = { ...store.settingsByWs[store.wsEmptyId] };
      store.membersByWs[id] = [{ memberId: "m-pm-1", displayName: "Aarav Mehta", avatarUrl: "https://avatars.githubusercontent.com/u/101?v=4", githubLogin: "aaravm-acme", role: "PM", joinedAt: new Date().toISOString() }];
      store.invitesByWs[id] = [];
      sendJson(res, 201, ws);
    });
  }

  if (pathname === "/api/invites/accept" && method === "POST") {
    return sendJson(res, 200, { workspaceId: store.wsMainId, role: "DEVELOPER" });
  }

  const wsMatch = pathname.match(/^\/api\/workspaces\/([^/]+)(\/.*)?$/);
  if (!wsMatch) {
    return sendJson(res, 404, { error: "NOT_FOUND", message: "Endpoint not found" });
  }
  const wsId = wsMatch[1];
  const subPath = wsMatch[2] || "";
  if (!store.workspaces.some((w) => w.id === wsId)) {
    return sendJson(res, 404, { error: "NOT_FOUND", message: "Workspace not found" });
  }

  const isEmpty = wsId !== store.wsMainId;
  const repoParam = url.searchParams.get("repo");
  const isDev = role === "DEVELOPER";
  const devLogin = "sarak-acme";

  const scopedPrs = isEmpty ? [] : store.pullRequests
    .filter((p) => (!repoParam || p.repo.id === repoParam))
    .filter((p) => (!isDev || p.author.login === devLogin));

  if (subPath === "/repos" && method === "GET") {
    return sendJson(res, 200, (store.reposByWs[wsId] || []).filter((r) => r.tracked).map((r) => ({ id: r.id, fullName: r.fullName })));
  }

  if (subPath === "/repos/summary" && method === "GET") {
    if (isDev) return sendJson(res, 403, { error: "FORBIDDEN", message: "Insufficient permissions" });
    if (isEmpty) return sendJson(res, 200, []);
    const tracked = (store.reposByWs[wsId] || []).filter((r) => r.tracked && (!repoParam || r.id === repoParam));
    return sendJson(res, 200, tracked.map((r) => {
      const prs = store.pullRequests.filter((p) => p.repo.id === r.id);
      return {
        id: r.id,
        fullName: r.fullName,
        openPrs: prs.filter((p) => p.state === "open").length,
        mergedInRange: prs.filter((p) => p.state === "merged").length,
        waitingForReview: prs.filter((p) => p.state === "open" && !p.draft && p.reviewSummary.reviewers.length === 0).length,
        failingCi: prs.filter((p) => p.state === "open" && p.ciStatus === "FAILING").length,
        contributorsCount: store.contributors.filter((c) => c.repos.some((cr) => cr.id === r.id)).length
      };
    }));
  }

  if (subPath === "/summary" && method === "GET") {
    if (isEmpty) {
      return sendJson(res, 200, {
        mergedInRange: 0, openPrs: 0, waitingForReview: 0,
        medianReviewTurnaroundHours: null, averageReviewTurnaroundHours: null,
        flagsBySeverity: {}, flagsByRule: {},
        mergedPerDay: [], medianFirstReviewHoursPerDay: [],
        statusDistribution: { open: 0, inReview: 0, approved: 0, changesRequested: 0, draft: 0, merged: 0, closed: 0 }
      });
    }
    const open = scopedPrs.filter((p) => p.state === "open" && !p.draft && p.reviewSummary.reviewers.length === 0).length;
    const inReview = scopedPrs.filter((p) => p.state === "open" && !p.draft && p.reviewSummary.comments > 0 && p.reviewSummary.approvals === 0 && p.reviewSummary.changesRequested === 0).length;
    const approved = scopedPrs.filter((p) => p.state === "open" && p.reviewSummary.approvals > 0).length;
    const changesRequested = scopedPrs.filter((p) => p.state === "open" && p.reviewSummary.changesRequested > 0).length;
    const draft = scopedPrs.filter((p) => p.state === "open" && p.draft).length;
    const merged = scopedPrs.filter((p) => p.state === "merged").length;
    const closed = scopedPrs.filter((p) => p.state === "closed").length;

    const scopedFlags = store.flags
      .filter((f) => (!repoParam || f.repo.id === repoParam))
      .filter((f) => !f.dismissed)
      .filter((f) => (!isDev || (f.pr && scopedPrs.some((p) => p.id === f.pr.id))));
    const flagsBySeverity = {};
    const flagsByRule = {};
    for (const f of scopedFlags) {
      flagsBySeverity[f.severity] = (flagsBySeverity[f.severity] || 0) + 1;
      flagsByRule[f.rule] = (flagsByRule[f.rule] || 0) + 1;
    }

    return sendJson(res, 200, {
      mergedInRange: merged,
      openPrs: scopedPrs.filter((p) => p.state === "open").length,
      waitingForReview: open,
      medianReviewTurnaroundHours: 3.2,
      averageReviewTurnaroundHours: 4.1,
      flagsBySeverity,
      flagsByRule,
      mergedPerDay: store.mergedPerDay,
      medianFirstReviewHoursPerDay: store.medianFirstReviewHoursPerDay,
      statusDistribution: { open, inReview, approved, changesRequested, draft, merged, closed }
    });
  }

  if (subPath === "/flags" && method === "GET") {
    if (isEmpty) return sendJson(res, 200, { items: [], nextCursor: null });
    const includeDismissed = url.searchParams.get("includeDismissed") === "true";
    const items = store.flags
      .filter((f) => (!repoParam || f.repo.id === repoParam))
      .filter((f) => (includeDismissed || !f.dismissed))
      .filter((f) => (!isDev || (f.pr && scopedPrs.some((p) => p.id === f.pr.id))));
    return sendJson(res, 200, paginate(items, url));
  }

  if (subPath === "/flags/dismiss") {
    if (isDev) return sendJson(res, 403, { error: "FORBIDDEN", message: "Insufficient permissions" });
    return readJsonBody(req).then((body) => {
      const target = store.flags.find((f) => f.rule === body.rule && f.subject.key === body.subjectKey);
      if (target) target.dismissed = method === "POST";
      sendJson(res, 200, { status: method === "POST" ? "DISMISSED" : "RESTORED" });
    });
  }

  if (subPath === "/standup" && method === "GET") {
    if (isEmpty) return sendJson(res, 200, { from: new Date().toISOString(), to: new Date().toISOString(), repos: [] });
    const tracked = (store.reposByWs[wsId] || []).filter((r) => r.tracked && (!repoParam || r.id === repoParam));
    const repos = tracked.map((r) => {
      const rPrs = scopedPrs.filter((p) => p.repo.id === r.id);
      const peopleMap = new Map();
      for (const p of rPrs) {
        if (!peopleMap.has(p.author.login)) {
          const c = store.contributors.find((x) => x.login === p.author.login);
          peopleMap.set(p.author.login, {
            githubId: p.author.githubId,
            login: p.author.login,
            displayName: c?.displayName || p.author.login,
            shipped: [],
            inProgress: [],
            blockers: []
          });
        }
        const entry = peopleMap.get(p.author.login);
        if (p.state === "merged") entry.shipped.push({ pr: { id: p.id, number: p.number }, title: p.title });
        else if (p.state === "open") entry.inProgress.push({ pr: { id: p.id, number: p.number }, title: p.title });
        for (const f of store.flags.filter((fl) => !fl.dismissed && fl.pr?.id === p.id)) {
          entry.blockers.push({ rule: f.rule, severity: f.severity, detail: f.detail, pr: f.pr, title: p.title });
        }
      }
      return { id: r.id, fullName: r.fullName, people: [...peopleMap.values()] };
    });
    return sendJson(res, 200, { from: new Date(Date.now() - 86400_000).toISOString(), to: new Date().toISOString(), repos });
  }

  if (subPath === "/activity" && method === "GET") {
    if (isEmpty) return sendJson(res, 200, { items: [], nextCursor: null });
    const type = url.searchParams.get("type");
    const items = store.activity
      .filter((a) => (!repoParam || a.repo.id === repoParam))
      .filter((a) => (!type || a.type === type))
      .filter((a) => (!isDev || a.actor.login === devLogin));
    return sendJson(res, 200, paginate(items, url));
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

  if (subPath === "/team" && method === "GET") {
    if (isEmpty) return sendJson(res, 200, []);
    const list = store.contributors
      .filter((c) => (!repoParam || c.repos.some((r) => r.id === repoParam)))
      .map(scopeContributor);
    if (isDev) {
      return sendJson(res, 200, list.map((c) => ({
        githubId: c.githubId, login: c.login, displayName: c.displayName, avatarUrl: c.avatarUrl, repos: c.repos
      })));
    }
    return sendJson(res, 200, list);
  }

  const devMatch = subPath.match(/^\/developers\/(\d+)\/profile$/);
  if (devMatch && method === "GET") {
    if (isEmpty) return sendJson(res, 404, { error: "NOT_FOUND", message: "Contributor not found" });
    const ghId = Number(devMatch[1]);
    if (isDev && ghId !== 102) return sendJson(res, 404, { error: "NOT_FOUND", message: "Contributor not found" });
    const c = store.contributors.find((x) => x.githubId === ghId);
    if (!c) return sendJson(res, 404, { error: "NOT_FOUND", message: "Contributor not found" });
    const scopedHeader = scopeContributor(c);
    const prs = store.pullRequests.filter((p) => p.author.githubId === ghId && (!repoParam || p.repo.id === repoParam));
    const tl = store.activity.filter((a) => a.actor.githubId === ghId && (!repoParam || a.repo.id === repoParam));
    const revs = store.pullRequests
      .filter((p) => !repoParam || p.repo.id === repoParam)
      .flatMap((p) => (p.reviews || []).filter((r) => r.reviewer.githubId === ghId).map((r) => ({
        id: `rev-${p.number}-${r.reviewer.githubId}`,
        repo: p.repo,
        pr: { id: p.id, number: p.number },
        prTitle: p.title,
        state: r.state,
        submittedAt: r.submittedAt
      })));
    return sendJson(res, 200, {
      header: scopedHeader,
      timeline: { items: tl, nextCursor: null },
      pullRequests: { items: prs, nextCursor: null },
      reviews: { items: revs, nextCursor: null }
    });
  }

  if (subPath === "/pull-requests" && method === "GET") {
    const state = url.searchParams.get("state");
    const q = (url.searchParams.get("q") || "").toLowerCase();
    const author = (url.searchParams.get("author") || "").toLowerCase();
    const filtered = scopedPrs
      .filter((p) => {
        if (!state || state === "all") return true;
        if (state === "draft") return p.state === "open" && p.draft;
        return p.state === state;
      })
      .filter((p) => (!author || p.author.login.toLowerCase() === author || String(p.author.githubId) === author))
      .filter((p) => (!q || p.title.toLowerCase().includes(q) || String(p.number).includes(q) || p.headRef.toLowerCase().includes(q) || p.author.login.toLowerCase().includes(q)));
    return sendJson(res, 200, paginate(filtered, url));
  }

  const prDetailMatch = subPath.match(/^\/pull-requests\/([^/]+)$/);
  if (prDetailMatch && method === "GET") {
    const pr = scopedPrs.find((p) => p.id === prDetailMatch[1]);
    if (!pr) return sendJson(res, 404, { error: "NOT_FOUND", message: "Pull request not found" });
    return sendJson(res, 200, pr);
  }

  if (subPath === "/settings") {
    if (method === "GET") return sendJson(res, 200, store.settingsByWs[wsId]);
    if (method === "PATCH") {
      if (isDev) return sendJson(res, 403, { error: "FORBIDDEN", message: "Insufficient permissions" });
      return readJsonBody(req).then((body) => {
        store.settingsByWs[wsId] = { ...store.settingsByWs[wsId], ...body, updatedAt: new Date().toISOString() };
        sendJson(res, 200, store.settingsByWs[wsId]);
      });
    }
  }

  if (subPath === "/github/installation" && method === "GET") {
    if (isDev) return sendJson(res, 403, { error: "FORBIDDEN", message: "Insufficient permissions" });
    const inst = store.installationByWs[wsId];
    if (!inst) return sendJson(res, 404, { error: "NOT_FOUND", message: "GitHub installation not found" });
    return sendJson(res, 200, inst);
  }

  if (subPath === "/github/install-url" && method === "POST") {
    if (isDev) return sendJson(res, 403, { error: "FORBIDDEN", message: "Insufficient permissions" });
    return sendJson(res, 200, { url: "https://github.com/apps/rollcall-local-dev/installations/new?state=mock-state" });
  }

  if (subPath === "/github/repos/available" && method === "GET") {
    if (isDev) return sendJson(res, 403, { error: "FORBIDDEN", message: "Insufficient permissions" });
    return sendJson(res, 200, store.reposByWs[wsId] || []);
  }

  if (subPath === "/github/repos/tracked" && method === "PUT") {
    if (isDev) return sendJson(res, 403, { error: "FORBIDDEN", message: "Insufficient permissions" });
    return readJsonBody(req).then((body) => {
      const ids = new Set(body.githubRepoIds || []);
      for (const r of store.reposByWs[wsId] || []) {
        r.tracked = ids.has(r.githubRepoId);
      }
      sendJson(res, 200, (store.reposByWs[wsId] || []).filter((r) => r.tracked));
    });
  }

  if (subPath === "/github/backfill") {
    if (isDev) return sendJson(res, 403, { error: "FORBIDDEN", message: "Insufficient permissions" });
    if (method === "POST") return sendJson(res, 202, store.backfillByWs[wsId] || { status: "COMPLETED" });
    if (method === "GET") return sendJson(res, 200, store.backfillByWs[wsId] || { status: "COMPLETED" });
  }

  if (subPath === "/ingest/status" && method === "GET") {
    if (isDev) return sendJson(res, 403, { error: "FORBIDDEN", message: "Insufficient permissions" });
    return sendJson(res, 200, {
      webhookEventsByStatus: isEmpty ? {} : { PROCESSED: 48, IGNORED: 3 },
      lastEventReceivedAt: isEmpty ? null : new Date().toISOString(),
      trackedRepos: isEmpty ? [] : (store.reposByWs[wsId] || []).filter((r) => r.tracked).map((r) => ({
        githubRepoId: r.githubRepoId, fullName: r.fullName, pullRequests: 6, commits: 21, reviews: 9, checkRuns: 7, issues: 2
      })),
      latestBackfillJob: store.backfillByWs[wsId] || null,
      warnings: []
    });
  }

  if (subPath === "/members" && method === "GET") {
    return sendJson(res, 200, store.membersByWs[wsId] || []);
  }

  const memberMatch = subPath.match(/^\/members\/([^/]+)$/);
  if (memberMatch) {
    if (isDev) return sendJson(res, 403, { error: "FORBIDDEN", message: "Insufficient permissions" });
    const members = store.membersByWs[wsId] || [];
    const target = members.find((m) => m.memberId === memberMatch[1]);
    if (!target) return sendJson(res, 404, { error: "NOT_FOUND", message: "Member not found" });
    const pmCount = members.filter((m) => m.role === "PM").length;
    if (method === "PATCH") {
      return readJsonBody(req).then((body) => {
        if (target.role === "PM" && body.role !== "PM" && pmCount <= 1) {
          return sendJson(res, 409, { error: "CONFLICT", message: "Workspace must retain at least one PM" });
        }
        target.role = body.role;
        sendJson(res, 200, target);
      });
    }
    if (method === "DELETE") {
      if (target.role === "PM" && pmCount <= 1) {
        return sendJson(res, 409, { error: "CONFLICT", message: "Workspace must retain at least one PM" });
      }
      store.membersByWs[wsId] = members.filter((m) => m.memberId !== memberMatch[1]);
      return sendJson(res, 204, null);
    }
  }

  if (subPath === "/invites") {
    if (isDev) return sendJson(res, 403, { error: "FORBIDDEN", message: "Insufficient permissions" });
    if (method === "GET") return sendJson(res, 200, store.invitesByWs[wsId] || []);
    if (method === "POST") {
      return readJsonBody(req).then((body) => {
        const id = `inv-${Date.now()}`;
        const created = {
          id,
          workspaceId: wsId,
          role: body.role || "DEVELOPER",
          githubLogin: body.githubLogin ? String(body.githubLogin).trim().replace(/^@/, "") : null,
          label: body.label ? String(body.label).trim() : null,
          expiresAt: new Date(Date.now() + 7 * 86400_000).toISOString(),
          token: `mock-token-${id}`,
          acceptUrl: `http://localhost:${PORT}/#/invite/mock-token-${id}`
        };
        (store.invitesByWs[wsId] ||= []).push({
          id,
          workspaceId: wsId,
          role: created.role,
          githubLogin: created.githubLogin,
          label: created.label,
          expiresAt: created.expiresAt,
          createdAt: new Date().toISOString(),
          createdBy: "Aarav Mehta"
        });
        sendJson(res, 201, created);
      });
    }
  }

  const invDel = subPath.match(/^\/invites\/([^/]+)$/);
  if (invDel && method === "DELETE") {
    if (isDev) return sendJson(res, 403, { error: "FORBIDDEN", message: "Insufficient permissions" });
    store.invitesByWs[wsId] = (store.invitesByWs[wsId] || []).filter((i) => i.id !== invDel[1]);
    return sendJson(res, 204, null);
  }

  return sendJson(res, 404, { error: "NOT_FOUND", message: "Endpoint not found" });
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url, `http://localhost:${PORT}`);
  if (url.pathname.startsWith("/api/")) {
    return handleApi(req, res, url);
  }

  const qRole = url.searchParams.get("role");
  const roleCookie = (qRole === "pm" || qRole === "developer")
    ? [`rollcall_dev_role=${qRole.toUpperCase()}; Path=/; SameSite=Lax`]
    : [];

  let relPath = url.pathname === "/" ? "index.html" : url.pathname.replace(/^\/+/, "");
  const fullPath = path.resolve(FRONTEND_DIR, relPath);
  if (!fullPath.startsWith(FRONTEND_DIR) || !fs.existsSync(fullPath) || fs.statSync(fullPath).isDirectory()) {
    res.writeHead(404);
    res.end("Not found");
    return;
  }

  const ext = path.extname(fullPath);
  const headers = { "Content-Type": MIME[ext] || "application/octet-stream" };
  if (roleCookie.length) headers["Set-Cookie"] = roleCookie;
  res.writeHead(200, headers);
  fs.createReadStream(fullPath).pipe(res);
});

server.listen(PORT, () => {
  console.log(`RollCall local mock server running at http://localhost:${PORT}`);
});
