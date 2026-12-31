import { escapeHtml, safeAvatarUrl, safeExternalUrl } from "./sanitize.js";
import { renderIcon } from "./icons.js";

export function buildGitHubPrUrl(fullName, number) {
  const repo = String(fullName || "").trim();
  const num = Number(number);
  if (!/^[A-Za-z0-9._-]+\/[A-Za-z0-9._-]+$/.test(repo) || !Number.isInteger(num) || num <= 0) {
    return null;
  }
  return safeExternalUrl(`https://github.com/${repo}/pull/${num}`, ["github.com"]);
}

export function renderRepoTagHtml(fullName) {
  const name = String(fullName || "");
  const isApi = name.includes("api");
  return `<span class="repo-tag ${isApi ? "repo-tag-api" : "repo-tag-web"}"><span class="repo-dot"></span>${escapeHtml(name)}</span>`;
}

export function getPrStatePillClass(state, draft = false) {
  if (draft) return "pill-neutral";
  const s = String(state || "").toLowerCase();
  if (s === "merged") return "pill-healthy";
  if (s === "closed") return "pill-neutral";
  if (s === "open") return "pill-info";
  return "pill-warning";
}

export function getCiPillClass(ciStatus) {
  const s = String(ciStatus || "").toUpperCase();
  if (s === "PASSING") return "pill-healthy";
  if (s === "FAILING") return "pill-danger";
  if (s === "PENDING") return "pill-warning";
  return "pill-neutral";
}

function getFlagBadgeClass(rule, severity) {
  if (rule === "FAILING_CI" || severity === "HIGH") return "flag-failing";
  if (rule === "STALE_REVIEW" || rule === "CHANGES_REQUESTED_STALE") return "flag-stale";
  if (rule === "LARGE_PR") return "flag-large";
  return "flag-quiet";
}

export function renderSkeletonViewHtml() {
  return `
    <div class="skeleton-grid">
      <div class="skeleton-box"></div>
      <div class="skeleton-box"></div>
      <div class="skeleton-box"></div>
      <div class="skeleton-box"></div>
    </div>
    <div class="skeleton-box" style="height: 220px;"></div>
  `;
}

export function renderEmptyViewHtml({ title, subtitle }) {
  return `
    <div class="state-card">
      <div class="state-card-title">${escapeHtml(title)}</div>
      <div class="state-card-sub">${escapeHtml(subtitle)}</div>
    </div>
  `;
}

export function renderErrorViewHtml({ title = "Unable to load data", message, retryable = false }) {
  return `
    <div class="state-card state-card-error">
      <div class="state-card-title">${escapeHtml(title)}</div>
      <div class="state-card-sub">${escapeHtml(message)}</div>
      ${retryable ? `<button type="button" class="btn btn-primary" id="live-retry-btn">Retry</button>` : ""}
    </div>
  `;
}

export function renderSidebarNavHtml({ pm = false, activeRoute = "#/dashboard" } = {}) {
  const link = (href, label, iconName) => `
    <a href="${escapeHtml(href)}" class="nav-link ${activeRoute === href ? "active" : ""}">
      <span class="nav-link-left">${renderIcon(iconName)}${escapeHtml(label)}</span>
    </a>
  `;
  if (pm) {
    return `
      <div class="nav-section-title">Telemetry</div>
      ${link("#/dashboard", "Dashboard", "dashboard")}
      ${link("#/team", "Team Roster", "team")}
      ${link("#/prs", "Pull Requests", "prs")}
      ${link("#/tasks", "Tasks Board", "tasks")}
      ${link("#/calendar", "Calendar & Avail", "calendar")}
      <div class="nav-section-title">Sitrep &amp; Config</div>
      ${link("#/reports", "Standup & Reports", "reports")}
      ${link("#/onboarding", "GitHub & Members", "onboarding")}
      ${link("#/settings", "Settings", "settings")}
    `;
  }
  return `
    <div class="nav-section-title">My Workspace</div>
    ${link("#/dashboard", "My Dashboard", "dashboard")}
    ${link("#/prs", "My Pull Requests", "prs")}
    ${link("#/developer", "My Profile & Sitrep", "user")}
    ${link("#/tasks", "My Tasks", "tasks")}
    ${link("#/calendar", "My Calendar", "calendar")}
  `;
}

export function renderLoginViewHtml({ loginError = false } = {}) {
  return `
    <div class="login-screen-wrap">
      <div class="login-card" style="box-shadow:var(--shadow-floating); border-radius:var(--radius-lg);">
        <div class="login-header">
          <div class="brand-symbol" style="width:48px; height:48px; border-radius:14px; margin:0 auto 1.25rem;">
            ${renderIcon("brand")}
          </div>
          <h1 class="login-title">RollCall</h1>
          <p class="login-sub">Work-visibility without meeting overhead or developer surveillance</p>
        </div>
        ${loginError ? `<div class="warning-banner">GitHub sign-in could not be completed. Please try again.</div>` : ""}
        <a href="/oauth2/authorization/github" class="btn btn-primary" style="display:block;text-align:center;width:100%;padding:0.75rem;font-size:0.9rem;text-decoration:none;">
          Continue with GitHub
        </a>
        <div class="login-divider"><span>OR</span></div>
        <button type="button" class="btn btn-secondary" id="view-demo-btn" style="width:100%;">View demo</button>
        <div class="login-disclaimer">
          <strong>Privacy By Design:</strong> RollCall pulls activity signals from PRs and commits. It never ranks developers or logs keystrokes.
        </div>
      </div>
    </div>
  `;
}

export function renderCreateWorkspaceViewHtml() {
  return `
    <div class="login-screen-wrap">
      <div class="login-card">
        <h2 class="login-title">Create your workspace</h2>
        <p class="login-sub">Set up a workspace to connect your GitHub App installation and invite your team.</p>
        <form id="create-workspace-form">
          <div style="margin-bottom:1rem;">
            <label for="new-workspace-name" style="display:block;font-size:0.8rem;margin-bottom:0.4rem;">Workspace name</label>
            <input type="text" id="new-workspace-name" class="form-control" style="width:100%;" maxlength="100" required placeholder="Acme Engineering">
          </div>
          <div id="create-ws-error" class="state-card-sub" style="color:var(--red);"></div>
          <button type="submit" class="btn btn-primary" style="width:100%;">Create workspace</button>
        </form>
      </div>
    </div>
  `;
}

export function renderInviteAcceptPromptHtml() {
  return `
    <div class="state-card">
      <div class="state-card-title">Sign in to accept workspace invite</div>
      <div class="state-card-sub">Please continue with GitHub to accept this invitation.</div>
      <a href="/oauth2/authorization/github" class="btn btn-primary">Continue with GitHub</a>
    </div>
  `;
}

export function renderDashboardHeroAndKpisHtml({ workspaceName, scopeLabel, summary, activeFlagsCount }) {
  const turnaround = summary?.medianReviewTurnaroundHours != null
    ? `${Number(summary.medianReviewTurnaroundHours).toFixed(1)}h`
    : "—";
  return `
    <div class="hero-deck">
      <div class="hero-deck-header">
        <div class="hero-deck-title-group">
          <h1>Engineering Sitrep</h1>
          <div class="hero-deck-sub">${escapeHtml(workspaceName)} · ${escapeHtml(scopeLabel)}</div>
        </div>
      </div>
      <div class="kpi-unified-bar">
        <div class="kpi-cell">
          <div class="kpi-label-row"><span class="dot dot-green"></span>Merged (7d)</div>
          <div class="kpi-value tabular-nums">${escapeHtml(summary?.mergedInRange ?? 0)}</div>
          <div class="kpi-sub">PRs shipped in range</div>
        </div>
        <div class="kpi-cell">
          <div class="kpi-label-row"><span class="dot dot-amber"></span>Waiting review</div>
          <div class="kpi-value tabular-nums">${escapeHtml(summary?.waitingForReview ?? 0)}</div>
          <div class="kpi-sub">${escapeHtml(summary?.openPrs ?? 0)} open PRs total</div>
        </div>
        <div class="kpi-cell">
          <div class="kpi-label-row"><span class="dot dot-red"></span>Active flags</div>
          <div class="kpi-value tabular-nums">${escapeHtml(activeFlagsCount ?? 0)}</div>
          <div class="kpi-sub">Rule-evaluated blockers</div>
        </div>
        <div class="kpi-cell">
          <div class="kpi-label-row"><span class="dot dot-green"></span>Median review</div>
          <div class="kpi-value tabular-nums">${escapeHtml(turnaround)}</div>
          <div class="kpi-sub">First-review turnaround</div>
        </div>
      </div>
    </div>
  `;
}

export function renderDonutStatusChartHtml(dist) {
  const d = dist || {};
  const merged = Number(d.merged || 0);
  const inReview = Number(d.inReview || 0) + Number(d.approved || 0);
  const openDraft = Number(d.open || 0) + Number(d.draft || 0);
  const changesReq = Number(d.changesRequested || 0) + Number(d.closed || 0);
  const total = merged + inReview + openDraft + changesReq;

  const c = 282.74;
  const gap = 2.5;
  const seg = (count) => (total === 0 || count === 0 ? 0 : Math.max(0, (count / total) * c - gap));
  const pMerged = total > 0 ? (merged / total) * c : 0;
  const pReview = total > 0 ? (inReview / total) * c : 0;
  const pOpen = total > 0 ? (openDraft / total) * c : 0;

  return `
    <div class="donut-chart-card">
      <div class="card-header" style="margin-bottom:0.75rem;">
        <div>
          <h3 class="card-title">PR Status Distribution</h3>
          <span class="muted" style="font-size:0.75rem;">Current pull request states</span>
        </div>
      </div>
      <div class="donut-layout">
        <div class="donut-svg-wrap">
          <svg viewBox="0 0 120 120">
            <circle cx="60" cy="60" r="45" fill="none" stroke="var(--border-subtle)" stroke-width="10" />
            <circle cx="60" cy="60" r="45" fill="none" stroke="var(--accent-green)" stroke-width="10" stroke-dasharray="${seg(merged)} ${c}" stroke-dashoffset="0" stroke-linecap="butt" />
            <circle cx="60" cy="60" r="45" fill="none" stroke="var(--accent-amber)" stroke-width="10" stroke-dasharray="${seg(inReview)} ${c}" stroke-dashoffset="${-pMerged}" stroke-linecap="butt" />
            <circle cx="60" cy="60" r="45" fill="none" stroke="#71717A" stroke-width="10" stroke-dasharray="${seg(openDraft)} ${c}" stroke-dashoffset="${-(pMerged + pReview)}" stroke-linecap="butt" />
            <circle cx="60" cy="60" r="45" fill="none" stroke="var(--accent-red)" stroke-width="10" stroke-dasharray="${seg(changesReq)} ${c}" stroke-dashoffset="${-(pMerged + pReview + pOpen)}" stroke-linecap="butt" />
          </svg>
          <div class="donut-center-metric">
            <div class="donut-center-val tabular-nums">${escapeHtml(total)}</div>
            <div class="donut-center-lbl" style="text-transform:none; font-size:11px;">PRs tracked</div>
          </div>
        </div>
        <div class="donut-legend">
          <div class="donut-legend-item"><div class="donut-legend-left"><span class="donut-dot" style="background:var(--accent-green);"></span><span>Merged</span></div><span class="donut-val tabular-nums">${escapeHtml(merged)}</span></div>
          <div class="donut-legend-item"><div class="donut-legend-left"><span class="donut-dot" style="background:var(--accent-amber);"></span><span>In review / Approved</span></div><span class="donut-val tabular-nums">${escapeHtml(inReview)}</span></div>
          <div class="donut-legend-item"><div class="donut-legend-left"><span class="donut-dot" style="background:#71717A;"></span><span>Open &amp; draft</span></div><span class="donut-val tabular-nums">${escapeHtml(openDraft)}</span></div>
          <div class="donut-legend-item"><div class="donut-legend-left"><span class="donut-dot" style="background:var(--accent-red);"></span><span>Changes req / Closed</span></div><span class="donut-val tabular-nums">${escapeHtml(changesReq)}</span></div>
        </div>
      </div>
    </div>
  `;
}

export function renderVelocityBarChartHtml(mergedPerDay = []) {
  const series = mergedPerDay.slice(-7);
  if (!series.length) {
    return `<div class="card"><div class="card-header"><h3 class="card-title">7-Day PR Velocity</h3></div><div class="muted">No merged PR data in range.</div></div>`;
  }
  const values = series.map((p) => Number(p.count || 0));
  const maxVal = Math.max(4, ...values);
  const avg = values.reduce((a, b) => a + b, 0) / values.length;
  const chartHeight = 112;
  const baselineY = 160;
  const avgY = baselineY - (avg / maxVal) * chartHeight;
  const barWidth = 28;
  const gap = 46;

  const bars = series.map((pt, idx) => {
    const val = Number(pt.count || 0);
    const barH = Math.max(val === 0 ? 2 : 0, (val / maxVal) * chartHeight);
    const x = 42 + idx * gap;
    const y = baselineY - barH;
    const fill = idx === series.length - 1 ? "#FAFAFA" : "var(--border-hover)";
    const shortDate = String(pt.date || "").slice(5);
    return `
      <g class="velocity-bar-group">
        <rect class="velocity-bar-rect" x="${x}" y="${y}" width="${barWidth}" height="${barH}" rx="4" fill="${fill}" />
        <text x="${x + barWidth / 2}" y="180" font-family="var(--font-mono)" font-size="10" fill="var(--text-subtle)" text-anchor="middle">${escapeHtml(shortDate)}</text>
      </g>
    `;
  }).join("");

  return `
    <div class="card" style="margin-bottom:0;">
      <div class="card-header">
        <div>
          <h3 class="card-title">7-Day PR Velocity</h3>
          <span class="muted" style="font-size:0.75rem;">Daily merged PRs vs average</span>
        </div>
        <span class="pill pill-neutral">${escapeHtml(series.length)} days</span>
      </div>
      <div class="chart-container">
        <svg class="svg-chart" viewBox="0 0 380 198" preserveAspectRatio="xMidYMid meet">
          <line x1="34" y1="160" x2="365" y2="160" stroke="var(--border)" stroke-width="1" />
          <line x1="34" y1="106" x2="365" y2="106" stroke="var(--border-subtle)" stroke-width="1" />
          <line x1="34" y1="52" x2="365" y2="52" stroke="var(--border-subtle)" stroke-width="1" />
          <line x1="34" y1="${avgY.toFixed(1)}" x2="365" y2="${avgY.toFixed(1)}" stroke="var(--text-subtle)" stroke-width="1" stroke-dasharray="4,4" />
          <text x="364" y="${(avgY - 5).toFixed(1)}" font-family="var(--font-mono)" font-size="9" fill="var(--text-muted)" text-anchor="end">avg ${avg.toFixed(1)}</text>
          ${bars}
        </svg>
      </div>
    </div>
  `;
}

export function renderTurnaroundLineChartHtml(series = []) {
  const pts = series.filter((p) => p.hours != null).slice(-7);
  if (!pts.length) {
    return `<div class="card" style="margin-bottom:0;"><div class="card-header"><h3 class="card-title">Review Turnaround</h3></div><div class="muted">No review turnaround data in range.</div></div>`;
  }
  const vals = pts.map((p) => Number(p.hours));
  const maxVal = Math.max(4, ...vals);
  const gap = pts.length > 1 ? 300 / (pts.length - 1) : 0;
  const coords = pts.map((p, idx) => ({
    x: 40 + idx * gap,
    y: 160 - (Number(p.hours) / maxVal) * 120,
    val: Number(p.hours),
    day: String(p.date || "").slice(5)
  }));
  const pathD = coords.map((c, idx) => `${idx === 0 ? "M" : "L"} ${c.x} ${c.y.toFixed(1)}`).join(" ");
  return `
    <div class="card" style="margin-bottom:0;">
      <div class="card-header">
        <div>
          <h3 class="card-title">Review Turnaround</h3>
          <span class="muted" style="font-size:0.75rem;">Median hours to first review</span>
        </div>
      </div>
      <div class="chart-container">
        <svg class="svg-chart" viewBox="0 0 380 200" preserveAspectRatio="xMidYMid meet">
          <line x1="30" y1="160" x2="360" y2="160" stroke="var(--border)" stroke-width="1" />
          <line x1="30" y1="95" x2="360" y2="95" stroke="var(--border-subtle)" stroke-dasharray="3,3" />
          <path d="${pathD}" fill="none" stroke="var(--accent-amber)" stroke-width="2.5" />
          ${coords.map((c) => `
            <circle cx="${c.x}" cy="${c.y.toFixed(1)}" r="4.5" fill="var(--accent-blue)" stroke="var(--bg-card)" stroke-width="2" />
            <text x="${c.x}" y="${(c.y - 9).toFixed(1)}" font-family="var(--font-mono)" font-size="9.5" fill="var(--text-main)" text-anchor="middle">${c.val.toFixed(1)}h</text>
            <text x="${c.x}" y="180" font-family="var(--font-mono)" font-size="10" fill="var(--text-muted)" text-anchor="middle">${escapeHtml(c.day)}</text>
          `).join("")}
        </svg>
      </div>
    </div>
  `;
}

export function renderRepoSummaryCardsHtml(repoSummaries = []) {
  if (!repoSummaries.length) return "";
  return `
    <div class="repo-summary-grid">
      ${repoSummaries.map((r) => `
        <div class="repo-summary-card">
          <div>
            <div class="repo-sum-header">
              ${renderRepoTagHtml(r.fullName)}
              <span class="mono muted" style="font-size:0.72rem;">${escapeHtml(r.contributorsCount)} contributors</span>
            </div>
          </div>
          <div class="repo-sum-metrics">
            <div class="repo-sum-metric-item"><span class="repo-sum-val tabular-nums">${escapeHtml(r.openPrs)}</span><span class="repo-sum-lbl">Open PRs</span></div>
            <div class="repo-sum-metric-item"><span class="repo-sum-val tabular-nums">${escapeHtml(r.mergedInRange)}</span><span class="repo-sum-lbl">Merged</span></div>
            <div class="repo-sum-metric-item"><span class="repo-sum-val tabular-nums">${escapeHtml(r.failingCi)}</span><span class="repo-sum-lbl">Failing CI</span></div>
          </div>
        </div>
      `).join("")}
    </div>
  `;
}

export function renderFlagsHtml(flags = [], { pm = false } = {}) {
  if (!flags.length) {
    return `<div class="muted">No active flags in this scope.</div>`;
  }
  return flags.map((f) => `
    <div class="attention-item">
      <div class="attention-left">
        ${f.repo?.fullName ? renderRepoTagHtml(f.repo.fullName) : ""}
        <span class="flag-badge ${getFlagBadgeClass(f.rule, f.severity)}">${escapeHtml(f.rule)}</span>
        <div class="attention-desc">
          <strong>${escapeHtml(f.subject?.label || "")}</strong> — ${escapeHtml(f.detail || "")}
        </div>
      </div>
      <div class="attention-meta">
        ${f.pr?.id ? `<button type="button" class="btn-pill-action pr-open-btn" data-pr-id="${escapeHtml(f.pr.id)}">View PR #${escapeHtml(f.pr.number)} ${renderIcon("arrowUpRight")}</button>` : ""}
        ${pm ? `
          <button type="button" class="btn btn-sm btn-secondary flag-dismiss-btn"
            data-rule="${escapeHtml(f.rule)}"
            data-key="${escapeHtml(f.subject?.key || "")}"
            data-dismissed="${f.dismissed ? "1" : "0"}">
            ${f.dismissed ? "Undismiss" : "Dismiss"}
          </button>
        ` : ""}
      </div>
    </div>
  `).join("");
}

export function renderStandupHtml(standup) {
  const repos = standup?.repos || [];
  if (!repos.length) {
    return `<div class="muted">No standup activity in the last 24 hours.</div>`;
  }
  const shippedAll = [];
  const inProgressAll = [];
  const blockersAll = [];
  for (const repo of repos) {
    for (const p of repo.people || []) {
      const name = p.displayName || p.login;
      for (const s of p.shipped || []) shippedAll.push({ ...s, person: name });
      for (const i of p.inProgress || []) inProgressAll.push({ ...i, person: name });
      for (const b of p.blockers || []) blockersAll.push({ ...b, person: name });
    }
  }

  return `
    <div class="standup-digest-grid" style="margin-bottom:1.25rem;">
      <div class="digest-col">
        <div class="digest-col-title"><span class="dot dot-green"></span>Shipped (${shippedAll.length})</div>
        <ul class="digest-list">
          ${shippedAll.slice(0, 4).map((s) => `
            <li>
              <span class="digest-text">${escapeHtml(s.person)}: ${escapeHtml(s.title)}</span>
              ${s.pr?.id ? `<button type="button" class="evidence-link pr-open-btn" data-pr-id="${escapeHtml(s.pr.id)}">#${escapeHtml(s.pr.number)}</button>` : ""}
            </li>
          `).join("") || `<li class="muted">No PRs merged in range</li>`}
        </ul>
      </div>
      <div class="digest-col">
        <div class="digest-col-title"><span class="dot dot-amber"></span>In Progress (${inProgressAll.length})</div>
        <ul class="digest-list">
          ${inProgressAll.slice(0, 4).map((i) => `
            <li>
              <span class="digest-text">${escapeHtml(i.person)}: ${escapeHtml(i.title)}</span>
              ${i.pr?.id ? `<button type="button" class="evidence-link pr-open-btn" data-pr-id="${escapeHtml(i.pr.id)}">#${escapeHtml(i.pr.number)}</button>` : ""}
            </li>
          `).join("") || `<li class="muted">No active PRs</li>`}
        </ul>
      </div>
      <div class="digest-col">
        <div class="digest-col-title"><span class="dot dot-red"></span>Blockers (${blockersAll.length})</div>
        <ul class="digest-list">
          ${blockersAll.slice(0, 4).map((b) => `
            <li>
              <span class="digest-text">${escapeHtml(b.rule)}: ${escapeHtml(b.detail)}</span>
              ${b.pr?.id ? `<button type="button" class="evidence-link pr-open-btn" data-pr-id="${escapeHtml(b.pr.id)}">#${escapeHtml(b.pr.number)}</button>` : ""}
            </li>
          `).join("") || `<li class="muted">No open blockers</li>`}
        </ul>
      </div>
    </div>
    <div class="dev-standup-list">
      ${repos.map((repo) => `
        <div style="margin-bottom:1rem;">
          <div style="margin-bottom:0.5rem;">${renderRepoTagHtml(repo.fullName)}</div>
          ${(repo.people || []).map((p) => `
            <div style="padding:0.45rem 0 0.45rem 0.85rem; border-left:2px solid var(--border); margin-bottom:0.45rem;">
              <div><strong>${escapeHtml(p.displayName || p.login)}</strong> <span class="mono muted">@${escapeHtml(p.login)}</span></div>
              ${(p.shipped || []).map((s) => `<div class="muted">Shipped #${escapeHtml(s.pr?.number)}: ${escapeHtml(s.title)}</div>`).join("")}
              ${(p.inProgress || []).map((i) => `<div class="muted">In progress #${escapeHtml(i.pr?.number)}: ${escapeHtml(i.title)}</div>`).join("")}
              ${(p.blockers || []).map((b) => `<div class="text-danger">Blocker [${escapeHtml(b.rule)}]: ${escapeHtml(b.detail)}</div>`).join("")}
            </div>
          `).join("")}
        </div>
      `).join("")}
    </div>
  `;
}

export function renderActivityHtml(items = []) {
  if (!items.length) return `<div class="muted">No activity in this range.</div>`;
  return items.map((a) => `
    <div class="feed-item">
      <div class="feed-body" style="flex:1;">
        <div class="feed-meta" style="display:flex;align-items:center;gap:0.5rem;flex-wrap:wrap;">
          ${a.repo?.fullName ? renderRepoTagHtml(a.repo.fullName) : ""}
          <span class="pill pill-neutral">${escapeHtml(a.type)}</span>
          <strong>@${escapeHtml(a.actor?.login || "unknown")}</strong>
          <span class="mono muted" style="font-size:0.74rem;margin-left:auto;">${escapeHtml(a.occurredAt || "")}</span>
        </div>
        <div class="feed-title" style="margin-top:0.25rem;">${escapeHtml(a.title || "")}</div>
      </div>
    </div>
  `).join("");
}

export function renderDashboardViewHtml(vm) {
  return `
    ${renderDashboardHeroAndKpisHtml({
      workspaceName: vm.workspaceName,
      scopeLabel: vm.scopeLabel,
      summary: vm.summary,
      activeFlagsCount: vm.flags.length
    })}

    <div class="standup-digest-card">
      <div class="standup-digest-header">
        <div>
          <h2 class="card-title">Daily Standup Digest</h2>
          <span class="muted" style="font-size:0.75rem;">Auto-compiled from GitHub activity</span>
        </div>
        <button type="button" class="btn btn-sm btn-secondary" id="copy-standup-btn">Copy for Slack</button>
      </div>
      ${renderStandupHtml(vm.standup)}
    </div>

    ${vm.pm && vm.repoSummaries.length ? renderRepoSummaryCardsHtml(vm.repoSummaries) : ""}

    <div class="analytics-grid-modern">
      ${renderDonutStatusChartHtml(vm.summary?.statusDistribution)}
      ${renderVelocityBarChartHtml(vm.summary?.mergedPerDay || [])}
      ${renderTurnaroundLineChartHtml(vm.summary?.medianFirstReviewHoursPerDay || [])}
    </div>

    <div class="card attention-card">
      <div class="card-header">
        <div class="card-title-group">
          <h2 class="card-title">Needs Attention (${escapeHtml(vm.flags.length)})</h2>
          <span class="pill pill-danger"><span class="dot dot-red"></span>Action required</span>
        </div>
      </div>
      <div class="attention-list" id="live-flags-list">
        ${renderFlagsHtml(vm.flags, { pm: vm.pm })}
      </div>
    </div>

    <div class="card activity-feed-card">
      <div class="card-header">
        <div class="card-title-group">
          <h3 class="card-title">Live Activity Feed</h3>
          <span class="pill pill-neutral">Chronological Telemetry</span>
        </div>
      </div>
      <div class="feed-items-list" id="live-activity-list">${renderActivityHtml(vm.activity)}</div>
      ${vm.hasMoreActivity ? `<button type="button" class="btn btn-secondary" id="load-more-activity-btn" style="margin-top:0.75rem;">Load more</button>` : ""}
    </div>
  `;
}

export function renderTeamGridHtml(team = [], { pm = false } = {}) {
  return `
    <div class="team-grid">
      ${team.map((m) => {
        const avatar = safeAvatarUrl(m.avatarUrl);
        const initials = (m.displayName || m.login || "?").slice(0, 2).toUpperCase();
        const isQuiet = pm && Number(m.daysSinceLastActivity || 0) >= 3;
        return `
          <a href="#/developer?githubId=${encodeURIComponent(m.githubId)}" class="team-card-modern" style="text-decoration:none;color:inherit;">
            <div>
              <div class="team-card-top-row">
                <div class="team-member-profile">
                  <div class="avatar-md">
                    ${avatar ? `<img src="${escapeHtml(avatar)}" alt="" style="width:100%;height:100%;border-radius:inherit;object-fit:cover;">` : escapeHtml(initials)}
                    <div class="avatar-status-badge" style="background:${isQuiet ? "var(--accent-amber)" : "var(--accent-green)"};"></div>
                  </div>
                  <div>
                    <div style="font-weight:600; font-size:0.94rem;">${escapeHtml(m.displayName || m.login)}</div>
                    <div class="muted" style="font-size:0.74rem;">@${escapeHtml(m.login)}${m.memberLinked === false ? " · External" : (m.role ? ` · ${escapeHtml(m.role)}` : "")}</div>
                  </div>
                </div>
                <span class="team-card-arrow" title="Open profile">${renderIcon("arrowUpRight")}</span>
              </div>
              <div class="team-repos-bar">
                ${(m.repos || []).map((r) => renderRepoTagHtml(r.fullName)).join(" ")}
              </div>
              ${pm && m.counts ? `
                <div class="team-stats-grid">
                  <div class="team-stat-item"><span class="team-stat-val tabular-nums">${escapeHtml(m.counts.prsOpened)}</span><span class="team-stat-lbl">PRs Opened</span></div>
                  <div class="team-stat-item"><span class="team-stat-val tabular-nums">${escapeHtml(m.counts.prsMerged)}</span><span class="team-stat-lbl">Merged</span></div>
                  <div class="team-stat-item"><span class="team-stat-val tabular-nums">${escapeHtml(m.counts.reviewsGiven)}</span><span class="team-stat-lbl">Reviews</span></div>
                </div>
              ` : ""}
            </div>
          </a>
        `;
      }).join("")}
    </div>
  `;
}

export function renderTeamViewHtml(vm) {
  if (!vm.members.length) {
    return renderEmptyViewHtml({
      title: "No contributors found",
      subtitle: "Connect a repository and run backfill to populate team telemetry."
    });
  }
  return `
    <div style="margin-bottom:1.25rem; display:flex; justify-content:space-between; align-items:center; flex-wrap:wrap; gap:1rem;">
      <div>
        <h2 style="font-size:1.25rem; font-weight:600; letter-spacing:-0.02em;">Team Roster</h2>
        <p class="muted" style="font-size:0.8rem;">${escapeHtml(vm.count)} contributors in scope</p>
      </div>
    </div>
    ${renderTeamGridHtml(vm.members, { pm: vm.pm })}
  `;
}

export function renderDeveloperProfileViewHtml(vm) {
  const h = vm.header || {};
  const avatar = safeAvatarUrl(h.avatarUrl);
  const initials = (h.displayName || h.login || "?").slice(0, 2).toUpperCase();
  return `
    <div class="profile-hero">
      <div style="display:flex;align-items:center;gap:1.1rem;flex-wrap:wrap;">
        <div class="avatar-lg">${avatar ? `<img src="${escapeHtml(avatar)}" alt="" style="width:100%;height:100%;border-radius:inherit;object-fit:cover;">` : escapeHtml(initials)}</div>
        <div>
          <h2 style="font-size:1.35rem;font-weight:700;">${escapeHtml(h.displayName || h.login)}</h2>
          <p class="muted" style="font-size:0.82rem;">@${escapeHtml(h.login)}${h.role ? ` · ${escapeHtml(h.role)}` : ""}</p>
          <div style="display:flex;gap:0.45rem;margin-top:0.5rem;flex-wrap:wrap;">
            ${(h.repos || []).map((r) => renderRepoTagHtml(r.fullName)).join(" ")}
          </div>
        </div>
      </div>
      <div class="profile-hero-stats">
        <div class="hero-stat-box"><span class="hero-stat-val tabular-nums">${escapeHtml(h.counts?.prsOpened ?? 0)}</span><span class="hero-stat-lbl">PRs Opened</span></div>
        <div class="hero-stat-box"><span class="hero-stat-val tabular-nums">${escapeHtml(h.counts?.prsMerged ?? 0)}</span><span class="hero-stat-lbl">Merged</span></div>
        <div class="hero-stat-box"><span class="hero-stat-val tabular-nums">${escapeHtml(h.counts?.reviewsGiven ?? 0)}</span><span class="hero-stat-lbl">Reviews</span></div>
      </div>
    </div>
    <div class="profile-tabs-header">
      <div class="profile-tabs-nav" id="profile-tabs">
        <button type="button" class="tab-btn active dev-tab-btn" data-tab="timeline">Activity Timeline (${escapeHtml(vm.timeline.length)})</button>
        <button type="button" class="tab-btn dev-tab-btn" data-tab="prs">Pull Requests (${escapeHtml(vm.pullRequests.length)})</button>
        <button type="button" class="tab-btn dev-tab-btn" data-tab="reviews">Reviews (${escapeHtml(vm.reviews.length)})</button>
      </div>
    </div>
    <div class="profile-tab-pane" id="dev-tab-content">${renderActivityHtml(vm.timeline)}</div>
  `;
}

export function renderPrRowsHtml(items = [], { viewMode = "card" } = {}) {
  if (!items.length) return `<div class="muted">No pull requests match these filters.</div>`;
  if (viewMode === "table") {
    return `
      <div class="table-responsive">
        <table class="data-table">
          <thead>
            <tr>
              <th>PR</th><th>Repository</th><th>Author</th><th>State</th><th>CI</th><th>Diff</th><th>GitHub</th>
            </tr>
          </thead>
          <tbody>
            ${items.map((pr) => {
              const ghUrl = buildGitHubPrUrl(pr.repo?.fullName, pr.number);
              return `
              <tr class="clickable-row pr-open-btn" data-pr-id="${escapeHtml(pr.id)}">
                <td><strong>#${escapeHtml(pr.number)}</strong> ${escapeHtml(pr.title)}</td>
                <td>${renderRepoTagHtml(pr.repo?.fullName || "")}</td>
                <td>@${escapeHtml(pr.author?.login || "unknown")}</td>
                <td><span class="pill ${getPrStatePillClass(pr.state, pr.draft)}">${escapeHtml(pr.draft ? "draft" : pr.state)}</span></td>
                <td><span class="pill ${getCiPillClass(pr.ciStatus)}">${escapeHtml(pr.ciStatus)}</span></td>
                <td class="mono"><span class="text-healthy">+${escapeHtml(pr.additions)}</span> / <span class="text-danger">-${escapeHtml(pr.deletions)}</span></td>
                <td>${ghUrl ? `<a href="${escapeHtml(ghUrl)}" target="_blank" rel="noopener noreferrer" class="btn-pill-action pr-github-link" title="Open PR on GitHub">GitHub ${renderIcon("arrowUpRight")}</a>` : ""}</td>
              </tr>
            `;
            }).join("")}
          </tbody>
        </table>
      </div>
    `;
  }

  return `
    <div class="pr-card-grid">
      ${items.map((pr) => {
        const ghUrl = buildGitHubPrUrl(pr.repo?.fullName, pr.number);
        return `
        <div class="pr-card-modern pr-open-btn" data-pr-id="${escapeHtml(pr.id)}">
          <div>
            <div class="pr-card-top">
              <div class="pr-author-wrap">
                <div class="avatar-sm">${escapeHtml((pr.author?.login || "GH").slice(0, 2).toUpperCase())}</div>
                <div>
                  <div style="font-weight:700; font-size:0.95rem;">@${escapeHtml(pr.author?.login || "unknown")}</div>
                  <div class="mono text-blue" style="font-size:0.74rem; font-weight:700;">#${escapeHtml(pr.number)} • ${escapeHtml(pr.headRef || "")}</div>
                </div>
              </div>
              <div style="display:flex;align-items:center;gap:0.4rem;">
                ${ghUrl ? `<a href="${escapeHtml(ghUrl)}" target="_blank" rel="noopener noreferrer" class="btn-pill-action pr-github-link" title="Open PR on GitHub">GitHub ${renderIcon("arrowUpRight")}</a>` : ""}
                <span class="pill ${getPrStatePillClass(pr.state, pr.draft)}">${escapeHtml(pr.draft ? "draft" : pr.state)}</span>
              </div>
            </div>
            <div class="pr-card-title">${escapeHtml(pr.title)}</div>
            <div class="pr-card-meta-row">
              <div><div class="pr-meta-label">Repository</div><div class="pr-meta-value">${renderRepoTagHtml(pr.repo?.fullName || "")}</div></div>
              <div><div class="pr-meta-label">Diff Lines</div><div class="pr-meta-value mono"><span class="text-healthy">+${escapeHtml(pr.additions)}</span> / <span class="text-danger">-${escapeHtml(pr.deletions)}</span></div></div>
              <div><div class="pr-meta-label">CI Status</div><div class="pr-meta-value"><span class="pill ${getCiPillClass(pr.ciStatus)}" style="font-size:0.65rem;">${escapeHtml(pr.ciStatus)}</span></div></div>
            </div>
          </div>
        </div>
      `;
      }).join("")}
    </div>
  `;
}

export function renderPullRequestsViewHtml(vm) {
  const f = vm.filters || {};
  return `
    <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:1rem;flex-wrap:wrap;gap:0.75rem;">
      <h2 style="font-size:1.25rem;font-weight:600;">Pull Requests</h2>
      <div class="view-switcher">
        <button type="button" class="view-switch-btn ${vm.viewMode === "card" ? "active" : ""}" data-view="card">Cards</button>
        <button type="button" class="view-switch-btn ${vm.viewMode === "table" ? "active" : ""}" data-view="table">Table</button>
      </div>
    </div>
    <div class="table-filter-bar">
      <form id="pr-filter-form" class="filter-group" style="display:flex;flex-wrap:wrap;gap:0.5rem;align-items:center;">
        <select id="pr-state-filter" class="form-control">
          <option value="all" ${f.state === "all" ? "selected" : ""}>All states</option>
          <option value="open" ${f.state === "open" ? "selected" : ""}>Open</option>
          <option value="merged" ${f.state === "merged" ? "selected" : ""}>Merged</option>
          <option value="closed" ${f.state === "closed" ? "selected" : ""}>Closed</option>
          <option value="draft" ${f.state === "draft" ? "selected" : ""}>Draft</option>
        </select>
        <input type="text" id="pr-q-filter" class="form-control" placeholder="Search title, #number, branch" value="${escapeHtml(f.q)}">
        ${vm.pm ? `<input type="text" id="pr-author-filter" class="form-control" placeholder="Author login" value="${escapeHtml(f.author)}">` : ""}
        <button type="submit" class="btn btn-primary">Filter</button>
      </form>
      <div class="mono muted" style="font-size:0.75rem;">Showing ${escapeHtml(vm.items.length)} pull requests</div>
    </div>
    <div id="live-pr-list">${renderPrRowsHtml(vm.items, { viewMode: vm.viewMode })}</div>
    ${vm.hasMore ? `<button type="button" class="btn btn-secondary" id="pr-load-more-btn" style="margin-top:0.75rem;">Load more</button>` : ""}
  `;
}

export function renderPrDrawerHtml(detail) {
  const ghUrl = buildGitHubPrUrl(detail.repo?.fullName, detail.number);
  return `
    <div class="drawer-section">
      <div style="display:flex;justify-content:space-between;align-items:center;gap:0.5rem;flex-wrap:wrap;margin-bottom:0.75rem;">
        <span class="pill ${getPrStatePillClass(detail.state, detail.draft)}">${escapeHtml(detail.draft ? "draft" : detail.state)}</span>
        <div style="display:flex;align-items:center;gap:0.5rem;flex-wrap:wrap;">
          <span class="mono muted" style="font-size:0.75rem;">${escapeHtml(detail.headRef)} → ${escapeHtml(detail.baseRef)}</span>
          ${ghUrl ? `<a href="${escapeHtml(ghUrl)}" target="_blank" rel="noopener noreferrer" class="btn btn-sm btn-secondary btn-pressed-sink">Open in GitHub ${renderIcon("arrowUpRight")}</a>` : ""}
        </div>
      </div>
      <div style="display:grid;grid-template-columns:repeat(2,1fr);gap:0.75rem;font-size:0.8rem;">
        <div><span class="muted">Author:</span> <strong>@${escapeHtml(detail.author?.login || "unknown")}</strong></div>
        <div><span class="muted">CI:</span> <span class="pill ${getCiPillClass(detail.ciStatus)}">${escapeHtml(detail.ciStatus)}</span></div>
        <div><span class="muted">Diff:</span> <span class="mono"><strong class="text-healthy">+${escapeHtml(detail.additions)}</strong> / <strong class="text-danger">-${escapeHtml(detail.deletions)}</strong></span></div>
        <div><span class="muted">Age:</span> <strong>${escapeHtml(detail.ageDays)}d</strong></div>
      </div>
    </div>
    <div class="drawer-section">
      <div class="drawer-section-title">Reviews (${escapeHtml(detail.reviews?.length || 0)})</div>
      ${(detail.reviews || []).map((r) => `
        <div class="settings-field-row" style="padding:0.5rem 0;">
          <span>@${escapeHtml(r.reviewer?.login || "unknown")}</span>
          <span class="pill ${r.state === "APPROVED" ? "pill-healthy" : (r.state === "CHANGES_REQUESTED" ? "pill-danger" : "pill-neutral")}">${escapeHtml(r.state)}</span>
        </div>
      `).join("") || `<div class="muted">No reviews yet.</div>`}
    </div>
    <div class="drawer-section">
      <div class="drawer-section-title">Check Runs (${escapeHtml(detail.checkRuns?.length || 0)})</div>
      ${(detail.checkRuns || []).map((c) => `
        <div class="settings-field-row" style="padding:0.45rem 0;">
          <span>${escapeHtml(c.name)}</span>
          <span class="pill ${c.conclusion === "success" ? "pill-healthy" : (c.conclusion === "failure" ? "pill-danger" : "pill-warning")}">${escapeHtml(c.conclusion || c.status)}</span>
        </div>
      `).join("") || `<div class="muted">No check runs.</div>`}
    </div>
    <div class="drawer-section">
      <div class="drawer-section-title">Linked Commits (${escapeHtml(detail.commits?.length || 0)})</div>
      ${(detail.commits || []).map((c) => `
        <div style="padding:0.45rem 0;border-bottom:1px solid var(--border-subtle);">
          <span class="mono text-blue">${escapeHtml(c.shortSha)}</span> ${escapeHtml(c.subject)}
        </div>
      `).join("") || `<div class="muted">No linked commits.</div>`}
    </div>
  `;
}

export function renderReviewsHtml(items = []) {
  if (!items.length) return `<div class="muted">No reviews in range.</div>`;
  return `
    <div class="timeline">
      ${items.map((r) => `
        <div class="timeline-item">
          <div class="timeline-dot dot-review"></div>
          <div class="timeline-content">
            <div class="timeline-meta">
              <span class="flag-badge">${escapeHtml(r.state)}</span>
              ${r.repo?.fullName ? renderRepoTagHtml(r.repo.fullName) : ""}
            </div>
            <div><strong>#${escapeHtml(r.pr?.number)}</strong> ${escapeHtml(r.prTitle)}</div>
          </div>
        </div>
      `).join("")}
    </div>
  `;
}

export function renderSettingsViewHtml(vm) {
  const s = vm.settings || {};
  const row = (key, label, value, min, max) => `
    <div class="settings-field-row">
      <label for="setting-${escapeHtml(key)}">${escapeHtml(label)}</label>
      <input type="number" id="setting-${escapeHtml(key)}" class="form-control" style="width:110px;" value="${escapeHtml(value)}" min="${min}" max="${max}">
    </div>
  `;
  return `
    <div class="settings-form-grid">
      <div class="card" style="padding:1.5rem;">
        <h3 style="margin-bottom:1rem;">Flag Threshold Settings</h3>
        <form id="live-settings-form">
          ${row("staleReviewDays", "Stale review days (1-90)", s.staleReviewDays, 1, 90)}
          ${row("largePrLines", "Large PR lines (50-10000)", s.largePrLines, 50, 10000)}
          ${row("quietDays", "Quiet contributor days (1-90)", s.quietDays, 1, 90)}
          ${row("changesRequestedStaleDays", "Changes requested stale days (1-90)", s.changesRequestedStaleDays, 1, 90)}
          ${row("bottleneckSharePercent", "Bottleneck share % (30-100)", s.bottleneckSharePercent, 30, 100)}
          ${row("bottleneckMinReviews", "Bottleneck min reviews (1-1000)", s.bottleneckMinReviews, 1, 1000)}
          ${row("bottleneckWindowDays", "Bottleneck window days (1-90)", s.bottleneckWindowDays, 1, 90)}
          <div id="settings-error" class="state-card-sub" style="color:var(--red);"></div>
          <button type="submit" class="btn btn-primary">Save Settings</button>
        </form>
      </div>
      <div class="privacy-callout-box">
        <div style="display:flex;align-items:center;gap:0.5rem;margin-bottom:0.35rem;">
          ${renderIcon("shield")}
          <span style="font-weight:800;font-size:0.9rem;">RollCall Ethical Engineering Guarantee</span>
        </div>
        <p style="font-size:0.82rem;color:var(--text-secondary);line-height:1.5;">
          "RollCall shows work signals, not productivity scores." RollCall does not rank engineers by commits or lines of code, measure keystrokes, or track screen time.
        </p>
      </div>
    </div>
  `;
}

export function renderPendingInvitesHtml(inviteList = [], nowMs = Date.now()) {
  if (!inviteList.length) {
    return `<div class="muted">No pending invites.</div>`;
  }
  return inviteList.map((inv) => {
    const primary = inv.label ? inv.label : (inv.githubLogin ? `@${inv.githubLogin}` : "Workspace Invite");
    const expiresMs = inv.expiresAt ? Date.parse(inv.expiresAt) : NaN;
    const isExpired = Number.isFinite(expiresMs) && expiresMs <= nowMs;
    const daysLeft = Number.isFinite(expiresMs) && !isExpired ? Math.max(0, Math.ceil((expiresMs - nowMs) / 86_400_000)) : 0;
    const createdDate = inv.createdAt ? String(inv.createdAt).slice(0, 10) : "";

    return `
      <div class="settings-field-row">
        <div>
          <div style="display:flex;align-items:center;gap:0.5rem;flex-wrap:wrap;">
            <strong>${escapeHtml(primary)}</strong>
            <span class="pill pill-neutral">${escapeHtml(inv.role)}</span>
            ${inv.githubLogin
              ? `<span class="pill pill-info">Restricted to @${escapeHtml(inv.githubLogin)}</span>`
              : `<span class="pill pill-warning">Open link</span>`}
            ${isExpired ? `<span class="pill pill-danger">Expired</span>` : ""}
          </div>
          <div class="settings-field-desc">
            ${createdDate ? `Created ${escapeHtml(createdDate)}` : ""}
            ${inv.createdBy ? ` • by ${escapeHtml(inv.createdBy)}` : ""}
            ${!isExpired && Number.isFinite(expiresMs) ? ` • Expires in ${escapeHtml(daysLeft)} day${daysLeft === 1 ? "" : "s"}` : ""}
          </div>
        </div>
        <button type="button" class="btn btn-secondary revoke-invite-btn" data-invite-id="${escapeHtml(inv.id)}">Revoke</button>
      </div>
    `;
  }).join("");
}

export function renderMembersListHtml(memberList = [], { pm = false } = {}) {
  if (!memberList.length) {
    return `<div class="muted">No members in this workspace.</div>`;
  }
  return memberList.map((m) => {
    const avatar = safeAvatarUrl(m.avatarUrl);
    const initials = (m.displayName || m.githubLogin || "?").slice(0, 2).toUpperCase();
    const joinedDate = m.joinedAt ? String(m.joinedAt).slice(0, 10) : "";
    return `
      <div class="settings-field-row">
        <div style="display:flex;align-items:center;gap:0.75rem;">
          <div class="avatar-sm">${avatar ? `<img src="${escapeHtml(avatar)}" alt="" style="width:100%;height:100%;border-radius:inherit;object-fit:cover;">` : escapeHtml(initials)}</div>
          <div>
            <div style="display:flex;align-items:center;gap:0.5rem;flex-wrap:wrap;">
              <strong>${escapeHtml(m.displayName || m.githubLogin || "Member")}</strong>
              ${m.githubLogin ? `<span class="mono muted">@${escapeHtml(m.githubLogin)}</span>` : ""}
              <span class="pill pill-neutral">${escapeHtml(m.role)}</span>
            </div>
            ${joinedDate ? `<div class="settings-field-desc">Joined ${escapeHtml(joinedDate)}</div>` : ""}
          </div>
        </div>
        ${pm ? `
          <div style="display:flex;align-items:center;gap:0.5rem;">
            <select class="form-control member-role-select" data-member-id="${escapeHtml(m.memberId)}" aria-label="Change role">
              <option value="PM" ${m.role === "PM" ? "selected" : ""}>PM</option>
              <option value="DEVELOPER" ${m.role === "DEVELOPER" ? "selected" : ""}>DEVELOPER</option>
            </select>
            <button type="button" class="btn btn-secondary remove-member-btn" data-member-id="${escapeHtml(m.memberId)}">Remove</button>
          </div>
        ` : ""}
      </div>
    `;
  }).join("");
}

export function renderOnboardingViewHtml(vm) {
  const { inst, ingest, availableRepos, memberList, inviteList, pm } = vm;
  return `
    <div class="onboarding-container">
      <div class="card" style="padding:1.25rem;margin-bottom:1rem;">
        <h3>GitHub App Connection</h3>
        ${inst ? `
          <div style="margin:0.5rem 0;">Connected to <strong>${escapeHtml(inst.accountLogin)}</strong> (${escapeHtml(inst.status)})</div>
          ${inst.diagnosticsAvailable ? `
            <div class="muted" style="font-size:0.85rem;">
              Missing permissions: ${escapeHtml((inst.missingPermissions || []).join(", ") || "None")} •
              Missing events: ${escapeHtml((inst.missingEvents || []).join(", ") || "None")}
            </div>
          ` : `<div class="muted">Live diagnostics unavailable right now.</div>`}
        ` : `
          <p class="muted" style="margin:0.5rem 0;">No GitHub App installation connected yet.</p>
          <button type="button" class="btn btn-primary" id="connect-github-btn">Connect GitHub App</button>
        `}
        ${ingest?.warnings?.length ? `
          <div class="warning-banner" style="margin-top:0.75rem;">
            ${renderIcon("alert")} Warnings: ${escapeHtml(ingest.warnings.join(", "))}
          </div>
        ` : ""}
      </div>

      ${inst ? `
        <div class="card" style="padding:1.25rem;margin-bottom:1rem;">
          <h3>Tracked Repositories</h3>
          <form id="tracked-repos-form">
            ${availableRepos.map((r) => `
              <label style="display:flex;gap:0.5rem;align-items:center;padding:0.35rem 0;">
                <input type="checkbox" name="repoId" value="${escapeHtml(r.githubRepoId)}" ${r.tracked ? "checked" : ""}>
                <span class="mono">${escapeHtml(r.fullName)}</span>
              </label>
            `).join("") || `<div class="muted">No repositories found on this installation.</div>`}
            <div style="display:flex;gap:0.75rem;margin-top:0.75rem;">
              <button type="submit" class="btn btn-primary">Save Tracked Repos</button>
              <button type="button" class="btn btn-secondary" id="start-backfill-btn">Run Backfill</button>
            </div>
          </form>
          <div id="backfill-status-box" class="muted" style="margin-top:0.75rem;">
            ${ingest?.latestBackfillJob ? `Latest backfill: ${escapeHtml(ingest.latestBackfillJob.status)}` : ""}
          </div>
        </div>
      ` : ""}

      <div class="card" style="padding:1.25rem;">
        <h3>Members &amp; Invites</h3>
        <div id="members-list-mount">
          ${renderMembersListHtml(memberList, { pm })}
        </div>
        <div id="member-action-error" class="state-card-sub" style="color:var(--red);margin-top:0.5rem;"></div>

        <h4 style="margin-top:1.5rem;margin-bottom:0.5rem;">Create Invite</h4>
        <form id="create-invite-form" style="display:flex;flex-direction:column;gap:0.65rem;max-width:520px;">
          <div>
            <input type="text" id="invite-login" class="form-control" style="width:100%;" placeholder="GitHub username (strongly recommended, e.g. octocat)">
            <div class="settings-field-desc">Only this GitHub account can accept the invite</div>
          </div>
          <div style="display:flex;gap:0.5rem;flex-wrap:wrap;">
            <input type="text" id="invite-label" class="form-control" style="flex:1;" maxlength="60" placeholder="Name or note (optional, max 60 chars)">
            <select id="invite-role" class="form-control">
              <option value="DEVELOPER">DEVELOPER</option>
              <option value="PM">PM</option>
            </select>
            <button type="submit" class="btn btn-primary">Create Invite</button>
          </div>
          <div id="invite-form-error" class="state-card-sub" style="color:var(--red);"></div>
        </form>
        <div id="created-invite-box"></div>

        <h4 style="margin-top:1.5rem;margin-bottom:0.5rem;">Pending Invites</h4>
        <div id="pending-invites-mount">
          ${renderPendingInvitesHtml(inviteList)}
        </div>
      </div>
    </div>
  `;
}

export function renderReportsViewHtml(vm) {
  return `
    <div class="standup-digest-card">
      <div class="standup-digest-header">
        <div>
          <h2 class="card-title">Daily Standup Digest</h2>
          <span class="muted" style="font-size:0.75rem;">Auto-compiled from GitHub activity</span>
        </div>
        <button type="button" class="btn btn-primary" id="reports-copy-slack-btn">Copy for Slack</button>
      </div>
      ${renderStandupHtml(vm.standup)}
    </div>
    <div class="state-card">
      <div class="state-card-title">Custom Reports — Coming soon</div>
      <div class="state-card-sub">Automated report generation is planned for a future milestone.</div>
    </div>
  `;
}

export function renderComingSoonViewHtml({ title, subtitle, feature }) {
  return `
    <div class="hero-deck">
      <div class="hero-deck-header">
        <div class="hero-deck-title-group">
          <h1>${escapeHtml(title)}</h1>
          <div class="hero-deck-sub">${escapeHtml(subtitle)}</div>
        </div>
        <span class="pill pill-neutral">Coming soon</span>
      </div>
    </div>
    <div class="state-card">
      <div class="state-card-title">${escapeHtml(feature)} — Coming soon</div>
      <div class="state-card-sub">This integration is planned for a future milestone.</div>
    </div>
  `;
}

export function safeGithubLink(url) {
  return safeExternalUrl(url, ["github.com"]);
}
