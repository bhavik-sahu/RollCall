import test from "node:test";
import assert from "node:assert/strict";
import { createInitialStore } from "../dev/fixtures.js";
import {
  renderActivityHtml,
  renderDashboardHeroAndKpisHtml,
  renderDonutStatusChartHtml,
  renderFlagsHtml,
  renderMembersListHtml,
  renderPendingInvitesHtml,
  renderPrDrawerHtml,
  renderPrRowsHtml,
  renderRepoSummaryCardsHtml,
  renderReviewsHtml,
  renderStandupHtml,
  renderTeamGridHtml,
  renderTurnaroundLineChartHtml,
  renderVelocityBarChartHtml
} from "../templates.js";

test("parity: dashboard templates render demo CSS classes and SVG charts from fixtures", () => {
  const store = createInitialStore();
  const hero = renderDashboardHeroAndKpisHtml({
    workspaceName: "Acme Engineering",
    scopeLabel: "2 repositories",
    summary: { mergedInRange: 5, openPrs: 6, waitingForReview: 2, medianReviewTurnaroundHours: 3.2 },
    activeFlagsCount: store.flags.length
  });
  assert.ok(hero.includes("hero-deck"));
  assert.ok(hero.includes("kpi-unified-bar"));
  assert.ok(hero.includes("kpi-cell"));

  const donut = renderDonutStatusChartHtml({ open: 2, inReview: 1, approved: 1, changesRequested: 1, draft: 1, merged: 5, closed: 2 });
  assert.ok(donut.includes("donut-chart-card"));
  assert.ok(donut.includes("donut-svg-wrap"));
  assert.ok(donut.includes("<svg"));

  const bar = renderVelocityBarChartHtml(store.mergedPerDay);
  assert.ok(bar.includes("svg-chart"));
  assert.ok(bar.includes("velocity-bar-group"));

  const line = renderTurnaroundLineChartHtml(store.medianFirstReviewHoursPerDay);
  assert.ok(line.includes("svg-chart"));
  assert.ok(line.includes("<path"));

  const repos = renderRepoSummaryCardsHtml([
    { id: store.repoApiId, fullName: "acme/api-server", openPrs: 4, mergedInRange: 2, failingCi: 1, contributorsCount: 4 }
  ]);
  assert.ok(repos.includes("repo-summary-grid"));
  assert.ok(repos.includes("repo-summary-card"));
  assert.ok(repos.includes("repo-tag-api"));

  const flags = renderFlagsHtml(store.flags, { pm: true });
  assert.ok(flags.includes("attention-item"));
  assert.ok(flags.includes("flag-badge"));
  assert.ok(flags.includes("flag-failing"));

  const standup = renderStandupHtml({
    repos: [{
      fullName: "acme/api-server",
      people: [{
        login: "sarak-acme",
        displayName: "Sara Khan",
        shipped: [{ pr: { id: "1", number: 145 }, title: "Fix lockfile filter" }],
        inProgress: [{ pr: { id: "2", number: 141 }, title: "Enforce tenant isolation" }],
        blockers: [{ rule: "STALE_REVIEW", detail: "Awaiting review", pr: { id: "2", number: 141 } }]
      }]
    }]
  });
  assert.ok(standup.includes("standup-digest-grid"));
  assert.ok(standup.includes("digest-col"));
  assert.ok(standup.includes("evidence-link"));

  const activity = renderActivityHtml(store.activity);
  assert.ok(activity.includes("feed-item"));
  assert.ok(activity.includes("repo-tag"));
});

test("parity: team, PR cards/table, drawer, and reviews render demo CSS classes", () => {
  const store = createInitialStore();

  const teamPm = renderTeamGridHtml(store.contributors, { pm: true });
  assert.ok(teamPm.includes("team-grid"));
  assert.ok(teamPm.includes("team-card-modern"));
  assert.ok(teamPm.includes("team-stats-grid"));

  const teamDev = renderTeamGridHtml(store.contributors, { pm: false });
  assert.ok(teamDev.includes("team-grid"));
  assert.equal(teamDev.includes("team-stats-grid"), false);

  const prCards = renderPrRowsHtml(store.pullRequests, { viewMode: "card" });
  assert.ok(prCards.includes("pr-card-grid"));
  assert.ok(prCards.includes("pr-card-modern"));
  assert.ok(prCards.includes("pill-healthy"));

  const prTable = renderPrRowsHtml(store.pullRequests, { viewMode: "table" });
  assert.ok(prTable.includes("data-table"));
  assert.ok(prTable.includes("clickable-row"));

  const drawer = renderPrDrawerHtml(store.pullRequests[1]);
  assert.ok(drawer.includes("drawer-section"));
  assert.ok(drawer.includes("drawer-section-title"));

  const reviews = renderReviewsHtml([
    { state: "APPROVED", pr: { number: 143 }, prTitle: "Cursor pagination", repo: { fullName: "acme/api-server" } }
  ]);
  assert.ok(reviews.includes("timeline-item"));
  assert.ok(reviews.includes("timeline-dot"));

  const invitesHtml = renderPendingInvitesHtml([
    { id: "i1", role: "DEVELOPER", githubLogin: "sara", label: "Backend Dev", createdAt: "2026-12-19T00:00:00Z", expiresAt: "2099-01-01T00:00:00Z", createdBy: "Aarav" },
    { id: "i2", role: "DEVELOPER", githubLogin: null, label: "Open Guest", createdAt: "2026-12-19T00:00:00Z", expiresAt: "2020-01-01T00:00:00Z", createdBy: "Aarav" }
  ], Date.parse("2026-12-20T00:00:00Z"));
  assert.ok(invitesHtml.includes("Backend Dev"));
  assert.ok(invitesHtml.includes("Restricted to @sara"));
  assert.ok(invitesHtml.includes("Open link"));
  assert.ok(invitesHtml.includes("Expired"));

  const membersHtml = renderMembersListHtml(store.membersByWs[store.wsMainId], { pm: true });
  assert.ok(membersHtml.includes("member-role-select"));
  assert.ok(membersHtml.includes("remove-member-btn"));
});
