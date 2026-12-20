import { escapeHtml } from "./sanitize.js";

export function renderFlagsHtml(flags = [], { pm = false } = {}) {
  if (!flags.length) {
    return `<div class="muted">No active flags in this scope.</div>`;
  }
  return flags.map((f) => `
    <div class="settings-field-row">
      <div>
        <div><strong>[${escapeHtml(f.severity)}] ${escapeHtml(f.rule)}</strong> — ${escapeHtml(f.subject?.label || "")}</div>
        <div class="settings-field-desc">${escapeHtml(f.repo?.fullName || "")} • ${escapeHtml(f.detail || "")}</div>
      </div>
      ${pm ? `
        <button type="button" class="btn btn-secondary flag-dismiss-btn"
          data-rule="${escapeHtml(f.rule)}"
          data-key="${escapeHtml(f.subject?.key || "")}"
          data-dismissed="${f.dismissed ? "1" : "0"}">
          ${f.dismissed ? "Undismiss" : "Dismiss"}
        </button>
      ` : ""}
    </div>
  `).join("");
}

export function renderStandupHtml(standup) {
  const repos = standup?.repos || [];
  if (!repos.length) {
    return `<div class="muted">No standup activity in the last 24 hours.</div>`;
  }
  return repos.map((repo) => `
    <div style="margin-bottom:1rem;">
      <div class="mono" style="font-weight:600;margin-bottom:0.4rem;">${escapeHtml(repo.fullName)}</div>
      ${(repo.people || []).map((p) => `
        <div style="padding:0.4rem 0 0.4rem 0.75rem;border-left:2px solid var(--border);margin-bottom:0.4rem;">
          <div><strong>${escapeHtml(p.displayName || p.login)}</strong> (@${escapeHtml(p.login)})</div>
          ${(p.shipped || []).map((s) => `<div class="muted">Shipped #${escapeHtml(s.pr?.number)}: ${escapeHtml(s.title)}</div>`).join("")}
          ${(p.inProgress || []).map((i) => `<div class="muted">In progress #${escapeHtml(i.pr?.number)}: ${escapeHtml(i.title)}</div>`).join("")}
          ${(p.blockers || []).map((b) => `<div style="color:var(--amber);">Blocker [${escapeHtml(b.rule)}]: ${escapeHtml(b.detail)}</div>`).join("")}
        </div>
      `).join("")}
    </div>
  `).join("");
}

export function renderActivityHtml(items = []) {
  if (!items.length) return `<div class="muted">No activity in this range.</div>`;
  return items.map((a) => `
    <div class="settings-field-row">
      <div>
        <div><strong>${escapeHtml(a.actor?.login || "unknown")}</strong> • ${escapeHtml(a.type)}</div>
        <div class="settings-field-desc">${escapeHtml(a.repo?.fullName || "")} • ${escapeHtml(a.title || "")}</div>
      </div>
      <div class="mono muted" style="font-size:0.75rem;">${escapeHtml(a.occurredAt || "")}</div>
    </div>
  `).join("");
}

export function renderPrRowsHtml(items = []) {
  if (!items.length) return `<div class="muted">No pull requests match these filters.</div>`;
  return items.map((pr) => `
    <div class="settings-field-row">
      <div>
        <div><strong>#${escapeHtml(pr.number)} ${escapeHtml(pr.title)}</strong></div>
        <div class="settings-field-desc">${escapeHtml(pr.repo?.fullName || "")} • ${escapeHtml(pr.state)} • CI: ${escapeHtml(pr.ciStatus)} • by @${escapeHtml(pr.author?.login || "unknown")}</div>
      </div>
      <button type="button" class="btn btn-secondary pr-open-btn" data-pr-id="${escapeHtml(pr.id)}">Details</button>
    </div>
  `).join("");
}

export function renderReviewsHtml(items = []) {
  if (!items.length) return `<div class="muted">No reviews in range.</div>`;
  return items.map((r) => `
    <div class="settings-field-row">
      <div><strong>${escapeHtml(r.state)}</strong> on #${escapeHtml(r.pr?.number)} ${escapeHtml(r.prTitle)}</div>
      <div class="mono muted">${escapeHtml(r.repo?.fullName || "")}</div>
    </div>
  `).join("");
}

