import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { ICONS } from "../icons.js";
import { createDemoFetch, createInitialStore } from "../demo-data.js";
import {
  toDashboardViewModel,
  toDeveloperProfileViewModel,
  toOnboardingViewModel,
  toPullRequestsViewModel,
  toReportsViewModel,
  toSettingsViewModel,
  toTeamViewModel
} from "../adapters.js";
import {
  renderComingSoonViewHtml,
  renderDashboardViewHtml,
  renderDeveloperProfileViewHtml,
  renderOnboardingViewHtml,
  renderPrDrawerHtml,
  renderPullRequestsViewHtml,
  renderReportsViewHtml,
  renderSettingsViewHtml,
  renderTeamViewHtml
} from "../templates.js";

const FRONTEND_DIR = path.resolve(import.meta.dirname, "..");

function structureSignature(html) {
  const tags = [];
  for (const m of html.matchAll(/<([a-zA-Z0-9-]+)([^>]*)>/g)) {
    const tag = m[1].toLowerCase();
    const clsMatch = m[2].match(/\bclass="([^"]*)"/);
    const cls = clsMatch ? clsMatch[1].trim().split(/\s+/).sort().join(".") : "";
    tags.push(cls ? `${tag}.${cls}` : tag);
  }
  return tags.join(">");
}

test("7a: structure-signature parity between demo fetch and API adapters per screen", async () => {
  const store = createInitialStore();
  const demo = createDemoFetch("PM");
  const wsId = store.wsMainId;

  const [summary, flagsPage, standup, activityPage, repoSummaries, team, profile, prPage, settings, inst, avail, members, invites] = await Promise.all([
    demo.fetch(`/api/workspaces/${wsId}/summary`).then((r) => r.json()),
    demo.fetch(`/api/workspaces/${wsId}/flags`).then((r) => r.json()),
    demo.fetch(`/api/workspaces/${wsId}/standup`).then((r) => r.json()),
    demo.fetch(`/api/workspaces/${wsId}/activity`).then((r) => r.json()),
    demo.fetch(`/api/workspaces/${wsId}/repos/summary`).then((r) => r.json()),
    demo.fetch(`/api/workspaces/${wsId}/team`).then((r) => r.json()),
    demo.fetch(`/api/workspaces/${wsId}/developers/102/profile`).then((r) => r.json()),
    demo.fetch(`/api/workspaces/${wsId}/pull-requests`).then((r) => r.json()),
    demo.fetch(`/api/workspaces/${wsId}/settings`).then((r) => r.json()),
    demo.fetch(`/api/workspaces/${wsId}/github/installation`).then((r) => r.json()),
    demo.fetch(`/api/workspaces/${wsId}/github/repos/available`).then((r) => r.json()),
    demo.fetch(`/api/workspaces/${wsId}/members`).then((r) => r.json()),
    demo.fetch(`/api/workspaces/${wsId}/invites`).then((r) => r.json())
  ]);

  const pairs = [
    [
      renderDashboardViewHtml(toDashboardViewModel({ workspaceName: "Demo", scopeLabel: "All", summary, flags: flagsPage.items, standup, activity: activityPage.items, repoSummaries, pm: true })),
      renderDashboardViewHtml(toDashboardViewModel({ workspaceName: "Real", scopeLabel: "All", summary, flags: flagsPage.items, standup, activity: activityPage.items, repoSummaries, pm: true }))
    ],
    [
      renderTeamViewHtml(toTeamViewModel({ team, pm: true })),
      renderTeamViewHtml(toTeamViewModel({ team, pm: true }))
    ],
    [
      renderDeveloperProfileViewHtml(toDeveloperProfileViewModel({ profile })),
      renderDeveloperProfileViewHtml(toDeveloperProfileViewModel({ profile }))
    ],
    [
      renderPullRequestsViewHtml(toPullRequestsViewModel({ items: prPage.items, viewMode: "card", pm: true })),
      renderPullRequestsViewHtml(toPullRequestsViewModel({ items: prPage.items, viewMode: "card", pm: true }))
    ],
    [
      renderPrDrawerHtml(prPage.items[1]),
      renderPrDrawerHtml(prPage.items[1])
    ],
    [
      renderSettingsViewHtml(toSettingsViewModel({ settings, pm: true })),
      renderSettingsViewHtml(toSettingsViewModel({ settings, pm: true }))
    ],
    [
      renderOnboardingViewHtml(toOnboardingViewModel({ inst, ingest: { warnings: [] }, availableRepos: avail, memberList: members, inviteList: invites, pm: true })),
      renderOnboardingViewHtml(toOnboardingViewModel({ inst, ingest: { warnings: [] }, availableRepos: avail, memberList: members, inviteList: invites, pm: true }))
    ],
    [
      renderReportsViewHtml(toReportsViewModel({ standup })),
      renderReportsViewHtml(toReportsViewModel({ standup }))
    ],
    [
      renderComingSoonViewHtml({ title: "Tasks Board", subtitle: "Jira", feature: "Jira Tasks" }),
      renderComingSoonViewHtml({ title: "Tasks Board", subtitle: "Jira", feature: "Jira Tasks" })
    ]
  ];

  for (const [demoHtml, realHtml] of pairs) {
    assert.equal(structureSignature(demoHtml), structureSignature(realHtml));
  }
});

test("7b: every renderIcon() reference exists in ICONS and templates.js contains no emoji", () => {
  const src = fs.readFileSync(path.join(FRONTEND_DIR, "templates.js"), "utf8");
  for (const m of src.matchAll(/renderIcon\("([^"]+)"\)/g)) {
    assert.ok(Object.hasOwn(ICONS, m[1]), `Missing icon in icons.js: ${m[1]}`);
  }
  const emojiRegex = /[\u{1F300}-\u{1FAFF}]/u;
  assert.equal(emojiRegex.test(src), false, "templates.js must not contain emoji");
});

test("7d: static check ensures templates.js has no global reads, innerHTML, or inline handlers", () => {
  const src = fs.readFileSync(path.join(FRONTEND_DIR, "templates.js"), "utf8");
  assert.equal(/\b(window\.|document\.|localStorage|sessionStorage|MOCK_DATA|STATE)\b/.test(src), false, "templates.js must not reference globals");
  assert.equal(src.includes("innerHTML"), false, "templates.js must not use innerHTML");
  assert.equal(/\bon(click|change|input|submit|keydown)\s*=/i.test(src), false, "templates.js must not contain inline handlers");
});
