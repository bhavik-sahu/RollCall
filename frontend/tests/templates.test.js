import test from "node:test";
import assert from "node:assert/strict";
import {
  renderActivityHtml,
  renderDashboardHeroAndKpisHtml,
  renderFlagsHtml,
  renderMembersListHtml,
  renderPendingInvitesHtml,
  renderPrDrawerHtml,
  renderPrRowsHtml,
  renderRepoSummaryCardsHtml,
  renderReviewsHtml,
  renderStandupHtml,
  renderTeamGridHtml
} from "../templates.js";

const HOSTILE = [
  "<img src=x onerror=alert(1)>",
  "\"><script>alert(1)</script>",
  "javascript:alert(1)",
  "Fix 'quotes' & `backticks`"
];

function assertSafeMarkup(html) {
  assert.equal(html.includes("<img"), false);
  assert.equal(html.includes("<script"), false);
  const withoutQuotedAttrs = html.replace(/"[^"]*"/g, "\"\"");
  assert.equal(/<[^>]*\bonerror\s*=/i.test(withoutQuotedAttrs), false);
  assert.equal(/href\s*=\s*["']?javascript:/i.test(html), false);
  assert.equal(/src\s*=\s*["']?javascript:/i.test(html), false);
  assert.equal(html.includes("Fix 'quotes'"), false);
  assert.equal(html.includes("`backticks`"), false);
}

test("all template functions escape hostile XSS strings and quotes/backticks", () => {
  for (const payload of HOSTILE) {
    const flagsHtml = renderFlagsHtml([
      {
        severity: "HIGH",
        rule: "STALE_REVIEW",
        repo: { fullName: payload },
        subject: { key: payload, label: payload },
        detail: payload,
        dismissed: false
      }
    ], { pm: true });
    assertSafeMarkup(flagsHtml);

    const standupHtml = renderStandupHtml({
      repos: [
        {
          fullName: payload,
          people: [
            {
              login: payload,
              displayName: payload,
              shipped: [{ pr: { number: 1 }, title: payload }],
              inProgress: [{ pr: { number: 2 }, title: payload }],
              blockers: [{ rule: "FAILING_CI", detail: payload }]
            }
          ]
        }
      ]
    });
    assertSafeMarkup(standupHtml);

    const activityHtml = renderActivityHtml([
      {
        type: "pr_opened",
        occurredAt: "2026-12-18T00:00:00Z",
        repo: { fullName: payload },
        actor: { login: payload },
        title: payload
      }
    ]);
    assertSafeMarkup(activityHtml);

    const prsHtml = renderPrRowsHtml([
      {
        id: payload,
        number: 42,
        title: payload,
        state: "open",
        ciStatus: "PASSING",
        repo: { fullName: payload },
        author: { login: payload }
      }
    ]);
    assertSafeMarkup(prsHtml);

    const reviewsHtml = renderReviewsHtml([
      {
        state: "APPROVED",
        pr: { number: 42 },
        prTitle: payload,
        repo: { fullName: payload }
      }
    ]);
    assertSafeMarkup(reviewsHtml);

    assertSafeMarkup(renderDashboardHeroAndKpisHtml({
      workspaceName: payload,
      scopeLabel: payload,
      summary: { mergedInRange: 1, openPrs: 1, waitingForReview: 1, medianReviewTurnaroundHours: 1.0 },
      activeFlagsCount: 1
    }));

    assertSafeMarkup(renderRepoSummaryCardsHtml([
      { id: payload, fullName: payload, openPrs: 1, mergedInRange: 1, failingCi: 0, contributorsCount: 1 }
    ]));

    assertSafeMarkup(renderTeamGridHtml([
      {
        githubId: 1,
        login: payload,
        displayName: payload,
        avatarUrl: payload,
        memberLinked: true,
        role: payload,
        repos: [{ fullName: payload }],
        counts: { prsOpened: 1, prsMerged: 1, reviewsGiven: 1 }
      }
    ], { pm: true }));

    assertSafeMarkup(renderPrDrawerHtml({
      number: 42,
      title: payload,
      state: "open",
      draft: false,
      headRef: payload,
      baseRef: payload,
      author: { login: payload },
      ciStatus: "PASSING",
      additions: 1,
      deletions: 1,
      ageDays: 1,
      reviews: [{ reviewer: { login: payload }, state: "APPROVED" }],
      checkRuns: [{ name: payload, status: "completed", conclusion: "success" }],
      commits: [{ shortSha: "abc1234", subject: payload }]
    }));

    assertSafeMarkup(renderPendingInvitesHtml([
      {
        id: payload,
        role: "DEVELOPER",
        githubLogin: payload,
        label: payload,
        createdAt: "2026-12-20T00:00:00Z",
        expiresAt: "2026-12-27T00:00:00Z",
        createdBy: payload
      }
    ]));

    assertSafeMarkup(renderMembersListHtml([
      {
        memberId: payload,
        displayName: payload,
        avatarUrl: payload,
        githubLogin: payload,
        role: "PM",
        joinedAt: "2026-12-01T00:00:00Z"
      }
    ], { pm: true }));
  }
});
