import test from "node:test";
import assert from "node:assert/strict";
import {
  renderActivityHtml,
  renderFlagsHtml,
  renderPrRowsHtml,
  renderReviewsHtml,
  renderStandupHtml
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
  }
});
