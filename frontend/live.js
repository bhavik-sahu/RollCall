import { createApiClient, ApiError } from "./api.js";
import { escapeHtml, safeAvatarUrl } from "./sanitize.js";
import { mergeCursorPage, buildQuery } from "./pagination.js";
import {
  renderDashboardHeroAndKpisHtml,
  renderDonutStatusChartHtml,
  renderVelocityBarChartHtml,
  renderTurnaroundLineChartHtml,
  renderRepoSummaryCardsHtml,
  renderRepoTagHtml,
  renderFlagsHtml,
  renderStandupHtml,
  renderActivityHtml,
  renderTeamGridHtml,
  renderPrRowsHtml,
  renderPrDrawerHtml,
  renderReviewsHtml,
  renderPendingInvitesHtml,
  renderMembersListHtml
} from "./templates.js";

export {
  renderDashboardHeroAndKpisHtml,
  renderDonutStatusChartHtml,
  renderVelocityBarChartHtml,
  renderTurnaroundLineChartHtml,
  renderRepoSummaryCardsHtml,
  renderRepoTagHtml,
  renderFlagsHtml,
  renderStandupHtml,
  renderActivityHtml,
  renderTeamGridHtml,
  renderPrRowsHtml,
  renderPrDrawerHtml,
  renderReviewsHtml,
  renderPendingInvitesHtml,
  renderMembersListHtml
};

const SESSION_WORKSPACE_KEY = "rollcall_selected_workspace_id";
const PENDING_INVITE_KEY = "rollcall_pending_invite";
const INVITE_TTL_MS = 30 * 60 * 1000;

export function isValidGitHubInstallUrl(urlStr) {
  if (!urlStr || typeof urlStr !== "string") {
    return false;
  }
  try {
    const parsed = new URL(urlStr);
    return parsed.protocol === "https:"
      && parsed.hostname === "github.com"
      && parsed.pathname.startsWith("/apps/");
  } catch {
    return false;
  }
}

export function createInviteStorage(
  storage = typeof sessionStorage !== "undefined" ? sessionStorage : null,
  nowFn = () => Date.now()
) {
  function save(token) {
    if (!storage || !token) return;
    storage.setItem(PENDING_INVITE_KEY, JSON.stringify({ token, savedAt: nowFn() }));
  }

  function getValid() {
    if (!storage) return null;
    const raw = storage.getItem(PENDING_INVITE_KEY);
    if (!raw) return null;
    try {
      const parsed = JSON.parse(raw);
      if (!parsed?.token || typeof parsed.savedAt !== "number") {
        storage.removeItem(PENDING_INVITE_KEY);
        return null;
      }
      if (nowFn() - parsed.savedAt > INVITE_TTL_MS) {
        storage.removeItem(PENDING_INVITE_KEY);
        return null;
      }
      return parsed.token;
    } catch {
      storage.removeItem(PENDING_INVITE_KEY);
      return null;
    }
  }

  function clear() {
    storage?.removeItem(PENDING_INVITE_KEY);
  }

  return { save, getValid, clear };
}

export function createLiveApp() {
  const inviteStorage = createInviteStorage();
  let me = null;
  let workspaces = [];
  let activeWorkspace = null;
  let trackedRepos = [];
  let selectedRepoId = "all";
  let currentPrState = { items: [], nextCursor: null, hasMore: false, viewMode: "card", filters: { state: "open", author: "", q: "", from: "", to: "" } };
  let currentActivityState = { items: [], nextCursor: null, hasMore: false };
  let currentFlagsState = { items: [], nextCursor: null, hasMore: false, includeDismissed: false };
  let backfillPollTimer = null;

  const api = createApiClient({
    onUnauthorized: () => {
      me = null;
      activeWorkspace = null;
      if (!window.location.hash.startsWith("#/login")) {
        window.location.hash = "#/login";
      } else {
        handleLiveRoute();
      }
    },
    onWakingUp: (isWaking) => {
      const banner = document.getElementById("waking-up-banner");
      if (banner) {
        banner.style.display = isWaking ? "flex" : "none";
      }
    }
  });

  function getWorkspaceId() {
    return activeWorkspace?.workspaceId || null;
  }

  function isPm() {
    return activeWorkspace?.role === "PM";
  }

  function showToast(message) {
    const container = document.getElementById("toast-container");
    if (!container) return;
    const el = document.createElement("div");
    el.className = "toast";
    el.textContent = message;
    container.appendChild(el);
    setTimeout(() => el.remove(), 3500);
  }

  function renderSkeleton(container) {
    container.innerHTML = `
      <div class="skeleton-grid">
        <div class="skeleton-box"></div>
        <div class="skeleton-box"></div>
        <div class="skeleton-box"></div>
        <div class="skeleton-box"></div>
      </div>
      <div class="skeleton-box" style="height: 220px;"></div>
    `;
  }

  function renderErrorCard(container, message, onRetry) {
    container.innerHTML = `
      <div class="state-card state-card-error">
        <div class="state-card-title">Unable to load data</div>
        <div class="state-card-sub">${escapeHtml(message)}</div>
        ${onRetry ? `<button type="button" class="btn btn-primary" id="live-retry-btn">Retry</button>` : ""}
      </div>
    `;
    if (onRetry) {
      container.querySelector("#live-retry-btn")?.addEventListener("click", onRetry);
    }
  }

  function renderEmptyCard(container, title, subtitle) {
    container.innerHTML = `
      <div class="state-card">
        <div class="state-card-title">${escapeHtml(title)}</div>
        <div class="state-card-sub">${escapeHtml(subtitle)}</div>
      </div>
    `;
  }

  function renderShellChrome() {
    const demoBadge = document.getElementById("demo-data-badge");
    if (demoBadge) demoBadge.style.display = "none";
    const roleSwitcher = document.getElementById("role-switcher-container");
    if (roleSwitcher) roleSwitcher.style.display = "none";
    const brandSub = document.getElementById("brand-sub");
    if (brandSub) brandSub.textContent = "Work Visibility";
    const footerNote = document.getElementById("footer-mode-note");
    if (footerNote) footerNote.textContent = "Work signals, not productivity scores.";

    const userName = document.getElementById("user-name-display");
    const userRole = document.getElementById("user-role-badge");
    const userAvatar = document.getElementById("user-avatar-sm");
    if (me) {
      if (userName) userName.textContent = me.displayName || me.githubLogin || "Member";
      if (userRole) userRole.textContent = activeWorkspace ? activeWorkspace.role : "Signed in";
      if (userAvatar) {
        const safeUrl = safeAvatarUrl(me.avatarUrl);
        if (safeUrl) {
          userAvatar.innerHTML = `<img src="${escapeHtml(safeUrl)}" alt="" style="width:100%;height:100%;border-radius:inherit;object-fit:cover;">`;
        } else {
          userAvatar.textContent = (me.displayName || me.githubLogin || "RC").slice(0, 2).toUpperCase();
        }
      }
    }

    const wsName = document.getElementById("ws-name-display");
    const wsIcon = document.getElementById("ws-icon");
    const wsLabel = document.getElementById("sidebar-team-label");
    const pickerMount = document.getElementById("workspace-picker-mount");
    if (activeWorkspace) {
      if (wsName) wsName.textContent = activeWorkspace.workspaceName;
      if (wsIcon) wsIcon.textContent = (activeWorkspace.workspaceName || "RC").slice(0, 2).toUpperCase();
      if (wsLabel) wsLabel.textContent = `${activeWorkspace.role} • ${trackedRepos.length} tracked repos`;
    } else {
      if (wsName) wsName.textContent = "No workspace";
      if (wsLabel) wsLabel.textContent = "Create or join a workspace";
    }

    if (pickerMount) {
      if (workspaces.length > 1) {
        pickerMount.style.display = "block";
        pickerMount.innerHTML = `
          <select class="workspace-picker-select" id="workspace-picker-select" aria-label="Select workspace">
            ${workspaces.map((ws) => `
              <option value="${escapeHtml(ws.workspaceId)}" ${ws.workspaceId === activeWorkspace?.workspaceId ? "selected" : ""}>
                ${escapeHtml(ws.workspaceName)} (${escapeHtml(ws.role)})
              </option>
            `).join("")}
          </select>
        `;
        pickerMount.querySelector("#workspace-picker-select")?.addEventListener("change", async (e) => {
          const chosenId = e.target.value;
          sessionStorage.setItem(SESSION_WORKSPACE_KEY, chosenId);
          activeWorkspace = workspaces.find((w) => w.workspaceId === chosenId) || workspaces[0];
          selectedRepoId = "all";
          await loadTrackedRepos();
          renderShellChrome();
          handleLiveRoute();
        });
      } else {
        pickerMount.style.display = "none";
        pickerMount.innerHTML = "";
      }
    }

    renderLiveSidebarNav();
    renderLiveScopeSwitcher();
  }

  function renderLiveSidebarNav() {
    const nav = document.getElementById("nav-menu");
    if (!nav) return;
    if (!activeWorkspace) {
      nav.innerHTML = "";
      return;
    }
    const hash = window.location.hash.split("?")[0] || "#/dashboard";
    const link = (href, label) => `
      <a href="${href}" class="nav-link ${hash === href ? "active" : ""}">
        <span class="nav-link-left">${escapeHtml(label)}</span>
      </a>
    `;

    if (isPm()) {
      nav.innerHTML = `
        <div class="nav-section-title">Telemetry</div>
        ${link("#/dashboard", "Dashboard")}
        ${link("#/team", "Team Roster")}
        ${link("#/prs", "Pull Requests")}
        ${link("#/tasks", "Tasks Board")}
        ${link("#/calendar", "Calendar & Avail")}
        <div class="nav-section-title">Sitrep &amp; Config</div>
        ${link("#/reports", "Standup & Reports")}
        ${link("#/onboarding", "GitHub & Members")}
        ${link("#/settings", "Settings")}
      `;
    } else {
      nav.innerHTML = `
        <div class="nav-section-title">My Workspace</div>
        ${link("#/dashboard", "My Dashboard")}
        ${link("#/prs", "My Pull Requests")}
        ${link("#/developer", "My Profile & Sitrep")}
        ${link("#/tasks", "My Tasks")}
        ${link("#/calendar", "My Calendar")}
      `;
    }
  }

  function renderLiveScopeSwitcher() {
    const mount = document.getElementById("global-scope-mount");
    if (!mount) return;
    if (!activeWorkspace) {
      mount.innerHTML = "";
      return;
    }
    mount.innerHTML = `
      <select class="workspace-picker-select" id="live-scope-select" aria-label="Repository scope">
        <option value="all" ${selectedRepoId === "all" ? "selected" : ""}>All repos (${trackedRepos.length})</option>
        ${trackedRepos.map((r) => `
          <option value="${escapeHtml(r.id)}" ${selectedRepoId === r.id ? "selected" : ""}>${escapeHtml(r.fullName)}</option>
        `).join("")}
      </select>
    `;
    mount.querySelector("#live-scope-select")?.addEventListener("change", (e) => {
      selectedRepoId = e.target.value;
      handleLiveRoute();
    });
    const footerRepos = document.getElementById("footer-repos-summary");
    if (footerRepos) {
      footerRepos.textContent = trackedRepos.length
        ? `Repos: ${trackedRepos.map((r) => r.fullName).join(" • ")}`
        : "No tracked repositories";
    }
  }

  async function loadTrackedRepos() {
    const wsId = getWorkspaceId();
    if (!wsId) {
      trackedRepos = [];
      return;
    }
    try {
      const repos = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/repos`);
      trackedRepos = Array.isArray(repos) ? repos : [];
      if (selectedRepoId !== "all" && !trackedRepos.some((r) => r.id === selectedRepoId)) {
        selectedRepoId = "all";
      }
    } catch {
      trackedRepos = [];
    }
  }

  async function bootstrap() {
    const logoutBtn = document.getElementById("logout-btn");
    if (logoutBtn) {
      logoutBtn.addEventListener("click", async () => {
        try {
          await api.post("/api/logout", {});
        } catch {
          // Ignore error on logout
        }
        me = null;
        workspaces = [];
        activeWorkspace = null;
        sessionStorage.removeItem(SESSION_WORKSPACE_KEY);
        inviteStorage.clear();
        window.location.hash = "#/login";
      });
    }

    const prClose = document.getElementById("pr-drawer-close");
    const prOverlay = document.getElementById("pr-drawer-overlay");
    prClose?.addEventListener("click", () => {
      prOverlay?.classList.remove("open");
      if (prOverlay) prOverlay.style.display = "none";
    });
    prOverlay?.addEventListener("click", (e) => {
      if (e.target === prOverlay) {
        prOverlay.classList.remove("open");
        prOverlay.style.display = "none";
      }
    });

    const searchInput = document.getElementById("global-search-input");
    searchInput?.addEventListener("input", (e) => {
      if (window.location.hash.startsWith("#/prs")) {
        currentPrState.filters.q = e.target.value.trim();
      }
    });
    searchInput?.addEventListener("keydown", (e) => {
      if (e.key === "Enter" && searchInput.value.trim()) {
        currentPrState.filters.q = searchInput.value.trim();
        window.location.hash = "#/prs";
      }
    });

    window.addEventListener("hashchange", handleLiveRoute);

    try {
      me = await api.get("/api/me");
      workspaces = Array.isArray(me?.workspaces) ? me.workspaces : [];
      const savedWsId = sessionStorage.getItem(SESSION_WORKSPACE_KEY);
      activeWorkspace = workspaces.find((w) => w.workspaceId === savedWsId) || workspaces[0] || null;
      if (activeWorkspace) {
        sessionStorage.setItem(SESSION_WORKSPACE_KEY, activeWorkspace.workspaceId);
        await loadTrackedRepos();
      }
      renderShellChrome();
      const pendingToken = inviteStorage.getValid();
      if (pendingToken) {
        await renderInviteAcceptScreen(document.getElementById("app-view"), pendingToken);
        return;
      }
      if (!window.location.hash || window.location.hash === "#/" || window.location.hash.startsWith("#/login")) {
        window.location.hash = "#/dashboard";
      } else {
        await handleLiveRoute();
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 401) {
        renderShellChrome();
        renderLoginScreen(document.getElementById("app-view"));
        return;
      }
      renderShellChrome();
      renderErrorCard(document.getElementById("app-view"), err.message || "Failed to load session", bootstrap);
    }
  }

  function renderLoginScreen(container) {
    if (!container) return;
    const params = new URLSearchParams(window.location.hash.split("?")[1] || "");
    const loginErr = params.get("error");
    container.innerHTML = `
      <div class="login-screen-wrap">
        <div class="login-card" style="box-shadow:var(--shadow-floating); border-radius:var(--radius-lg);">
          <div class="login-header">
            <h1 class="login-title">RollCall</h1>
            <p class="login-sub">Work-visibility without meeting overhead or developer surveillance</p>
          </div>
          ${loginErr ? `<div class="warning-banner">GitHub sign-in could not be completed. Please try again.</div>` : ""}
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
    container.querySelector("#view-demo-btn")?.addEventListener("click", () => {
      const url = new URL(window.location.href);
      url.searchParams.set("demo", "1");
      url.hash = "#/dashboard";
      window.location.href = url.toString();
    });
  }

  function renderCreateWorkspaceScreen(container) {
    container.innerHTML = `
      <div class="login-screen-wrap">
        <div class="login-card">
          <h2 class="login-title">Create your workspace</h2>
          <p class="login-sub">Set up a workspace to connect your GitHub App installation and invite your team.</p>
          <form id="create-workspace-form">
            <div style="margin-bottom:1rem;">
              <label style="display:block;font-size:0.8rem;margin-bottom:0.4rem;">Workspace name</label>
              <input type="text" id="new-workspace-name" class="form-control" style="width:100%;" maxlength="100" required placeholder="Acme Engineering">
            </div>
            <div id="create-ws-error" class="state-card-sub" style="color:var(--red);"></div>
            <button type="submit" class="btn btn-primary" style="width:100%;">Create workspace</button>
          </form>
        </div>
      </div>
    `;
    container.querySelector("#create-workspace-form")?.addEventListener("submit", async (e) => {
      e.preventDefault();
      const name = container.querySelector("#new-workspace-name").value.trim();
      const errEl = container.querySelector("#create-ws-error");
      errEl.textContent = "";
      try {
        const created = await api.post("/api/workspaces", { name });
        me = await api.get("/api/me");
        workspaces = me.workspaces || [];
        activeWorkspace = workspaces.find((w) => w.workspaceId === created.id) || workspaces[0];
        if (activeWorkspace) {
          sessionStorage.setItem(SESSION_WORKSPACE_KEY, activeWorkspace.workspaceId);
        }
        await loadTrackedRepos();
        renderShellChrome();
        window.location.hash = "#/onboarding";
      } catch (err) {
        errEl.textContent = err.message || "Could not create workspace";
      }
    });
  }

  async function renderInviteAcceptScreen(container, token) {
    if (!me) {
      container.innerHTML = `
        <div class="state-card">
          <div class="state-card-title">Sign in to accept workspace invite</div>
          <div class="state-card-sub">Please continue with GitHub to accept this invitation.</div>
          <a href="/oauth2/authorization/github" class="btn btn-primary">Continue with GitHub</a>
        </div>
      `;
      return;
    }
    renderSkeleton(container);
    try {
      const accepted = await api.post("/api/invites/accept", { token });
      inviteStorage.clear();
      me = await api.get("/api/me");
      workspaces = me.workspaces || [];
      activeWorkspace = workspaces.find((w) => w.workspaceId === accepted.workspaceId) || workspaces[0];
      if (activeWorkspace) {
        sessionStorage.setItem(SESSION_WORKSPACE_KEY, activeWorkspace.workspaceId);
      }
      await loadTrackedRepos();
      renderShellChrome();
      showToast("Joined workspace");
      window.location.hash = "#/dashboard";
    } catch {
      inviteStorage.clear();
      renderErrorCard(container, "This invite link is invalid, expired, or cannot be accepted with your account.", null);
    }
  }

  async function handleLiveRoute() {
    if (backfillPollTimer) {
      clearTimeout(backfillPollTimer);
      backfillPollTimer = null;
    }
    const container = document.getElementById("app-view");
    if (!container) return;

    const hash = window.location.hash || "#/dashboard";
    const [route, queryStr] = hash.split("?");

    if (route.startsWith("#/invite/")) {
      const token = decodeURIComponent(route.slice("#/invite/".length));
      window.history.replaceState(null, "", "#/invite");
      inviteStorage.save(token);
      await renderInviteAcceptScreen(container, token);
      return;
    }
    if (route === "#/invite") {
      const pending = inviteStorage.getValid();
      if (pending) {
        await renderInviteAcceptScreen(container, pending);
      } else {
        renderErrorCard(container, "This invite link is invalid, expired, or cannot be accepted with your account.", null);
      }
      return;
    }

    if (route === "#/login" || !me) {
      renderLoginScreen(container);
      return;
    }

    if (!activeWorkspace) {
      renderCreateWorkspaceScreen(container);
      return;
    }

    if (!isPm() && (route === "#/team" || route === "#/onboarding" || route === "#/settings")) {
      window.location.hash = "#/dashboard";
      return;
    }

    renderLiveSidebarNav();
    const wsId = getWorkspaceId();

    switch (route) {
      case "#/dashboard":
        await renderLiveDashboard(container, wsId);
        break;
      case "#/team":
        await renderLiveTeam(container, wsId);
        break;
      case "#/developer": {
        const params = new URLSearchParams(queryStr || "");
        await renderLiveDeveloperProfile(container, wsId, params.get("githubId"));
        break;
      }
      case "#/prs":
        await renderLivePullRequests(container, wsId);
        break;
      case "#/onboarding":
        await renderLiveOnboarding(container, wsId);
        break;
      case "#/settings":
        await renderLiveSettings(container, wsId);
        break;
      case "#/reports":
        await renderLiveReports(container, wsId);
        break;
      case "#/tasks":
        container.innerHTML = `
          <div class="hero-deck"><div class="hero-deck-header"><div class="hero-deck-title-group"><h1>Tasks Board</h1><div class="hero-deck-sub">Jira integration</div></div><span class="pill pill-neutral">Coming soon</span></div></div>
          <div class="state-card"><div class="state-card-title">Jira Tasks — Coming soon</div><div class="state-card-sub">Task board integration is planned for a future milestone.</div></div>
        `;
        break;
      case "#/calendar":
        container.innerHTML = `
          <div class="hero-deck"><div class="hero-deck-header"><div class="hero-deck-title-group"><h1>Calendar &amp; Availability</h1><div class="hero-deck-sub">Schedule integration</div></div><span class="pill pill-neutral">Coming soon</span></div></div>
          <div class="state-card"><div class="state-card-title">Calendar &amp; Availability — Coming soon</div><div class="state-card-sub">Calendar integration is planned for a future milestone.</div></div>
        `;
        break;
      default:
        await renderLiveDashboard(container, wsId);
        break;
    }
  }

  async function renderLiveDashboard(container, wsId) {
    renderSkeleton(container);
    const repoQuery = buildQuery({ repo: selectedRepoId });
    try {
      const requests = [
        api.get(`/api/workspaces/${encodeURIComponent(wsId)}/summary${repoQuery}`),
        api.get(`/api/workspaces/${encodeURIComponent(wsId)}/flags${repoQuery}`),
        api.get(`/api/workspaces/${encodeURIComponent(wsId)}/standup${repoQuery}`),
        api.get(`/api/workspaces/${encodeURIComponent(wsId)}/activity${buildQuery({ repo: selectedRepoId, limit: 25 })}`),
        isPm() ? api.get(`/api/workspaces/${encodeURIComponent(wsId)}/repos/summary`) : Promise.resolve([])
      ];
      const [summary, flagsPage, standup, activityPage, repoSummaries] = await Promise.all(requests);
      currentFlagsState = { ...mergeCursorPage([], flagsPage), includeDismissed: false };
      currentActivityState = mergeCursorPage([], activityPage);

      const scopeLabel = selectedRepoId === "all"
        ? `${trackedRepos.length} repositories`
        : (trackedRepos.find((r) => r.id === selectedRepoId)?.fullName || "Selected repository");

      const bindPrButtons = () => {
        container.querySelectorAll(".pr-open-btn").forEach((btn) => {
          btn.addEventListener("click", () => openPrDrawer(wsId, btn.getAttribute("data-pr-id")));
        });
      };

      container.innerHTML = `
        ${renderDashboardHeroAndKpisHtml({
          workspaceName: activeWorkspace?.workspaceName || "RollCall",
          scopeLabel,
          summary,
          activeFlagsCount: currentFlagsState.items.length
        })}

        <div class="standup-digest-card">
          <div class="standup-digest-header">
            <div>
              <h2 class="card-title">Daily Standup Digest</h2>
              <span class="muted" style="font-size:0.75rem;">Auto-compiled from GitHub activity</span>
            </div>
            <button type="button" class="btn btn-sm btn-secondary" id="copy-standup-btn">Copy for Slack</button>
          </div>
          ${renderStandupHtml(standup)}
        </div>

        ${isPm() && Array.isArray(repoSummaries) && repoSummaries.length ? renderRepoSummaryCardsHtml(repoSummaries) : ""}

        <div class="analytics-grid-modern">
          ${renderDonutStatusChartHtml(summary.statusDistribution)}
          ${renderVelocityBarChartHtml(summary.mergedPerDay || [])}
          ${renderTurnaroundLineChartHtml(summary.medianFirstReviewHoursPerDay || [])}
        </div>

        <div class="card attention-card">
          <div class="card-header">
            <div class="card-title-group">
              <h2 class="card-title">Needs Attention (${currentFlagsState.items.length})</h2>
              <span class="pill pill-danger"><span class="dot dot-red"></span>Action required</span>
            </div>
          </div>
          <div class="attention-list" id="live-flags-list">
            ${renderFlagsHtml(currentFlagsState.items, { pm: isPm() })}
          </div>
        </div>

        <div class="card activity-feed-card">
          <div class="card-header">
            <div class="card-title-group">
              <h3 class="card-title">Live Activity Feed</h3>
              <span class="pill pill-neutral">Chronological Telemetry</span>
            </div>
          </div>
          <div class="feed-items-list" id="live-activity-list">${renderActivityHtml(currentActivityState.items)}</div>
          ${currentActivityState.hasMore ? `<button type="button" class="btn btn-secondary" id="load-more-activity-btn" style="margin-top:0.75rem;">Load more</button>` : ""}
        </div>
      `;

      bindFlagButtons(container, wsId);
      bindPrButtons();
      container.querySelector("#copy-standup-btn")?.addEventListener("click", () => copyStandupText(standup));
      container.querySelector("#load-more-activity-btn")?.addEventListener("click", async () => {
        const nextPage = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/activity${buildQuery({ repo: selectedRepoId, cursor: currentActivityState.nextCursor, limit: 25 })}`);
        currentActivityState = mergeCursorPage(currentActivityState.items, nextPage);
        container.querySelector("#live-activity-list").innerHTML = renderActivityHtml(currentActivityState.items);
        if (!currentActivityState.hasMore) {
          container.querySelector("#load-more-activity-btn")?.remove();
        }
      });
    } catch (err) {
      renderErrorCard(container, err.message, () => renderLiveDashboard(container, wsId));
    }
  }

  function bindFlagButtons(container, wsId) {
    container.querySelectorAll(".flag-dismiss-btn").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const rule = btn.getAttribute("data-rule");
        const subjectKey = btn.getAttribute("data-key");
        const isDismissed = btn.getAttribute("data-dismissed") === "1";
        try {
          if (isDismissed) {
            await api.del(`/api/workspaces/${encodeURIComponent(wsId)}/flags/dismiss`, { rule, subjectKey });
          } else {
            await api.post(`/api/workspaces/${encodeURIComponent(wsId)}/flags/dismiss`, { rule, subjectKey });
          }
          showToast(isDismissed ? "Flag restored" : "Flag dismissed");
          await renderLiveDashboard(container, wsId);
        } catch (err) {
          showToast(err.message);
        }
      });
    });
  }

  function copyStandupText(standup) {
    const lines = ["*RollCall Standup Digest*"];
    for (const repo of standup?.repos || []) {
      lines.push(`\n*${repo.fullName}*`);
      for (const p of repo.people || []) {
        lines.push(`• ${p.displayName || p.login}`);
        for (const s of p.shipped || []) lines.push(`  - Shipped #${s.pr?.number}: ${s.title}`);
        for (const i of p.inProgress || []) lines.push(`  - In progress #${i.pr?.number}: ${i.title}`);
        for (const b of p.blockers || []) lines.push(`  - Blocker (${b.rule}): ${b.detail}`);
      }
    }
    navigator.clipboard?.writeText(lines.join("\n"));
    showToast("Standup copied for Slack");
  }

  async function renderLiveTeam(container, wsId) {
    renderSkeleton(container);
    try {
      const team = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/team${buildQuery({ repo: selectedRepoId })}`);
      if (!Array.isArray(team) || !team.length) {
        renderEmptyCard(container, "No contributors found", "Connect a repository and run backfill to populate team telemetry.");
        return;
      }
      container.innerHTML = `
        <div style="margin-bottom:1.25rem; display:flex; justify-content:space-between; align-items:center; flex-wrap:wrap; gap:1rem;">
          <div>
            <h2 style="font-size:1.25rem; font-weight:600; letter-spacing:-0.02em;">Team Roster</h2>
            <p class="muted" style="font-size:0.8rem;">${escapeHtml(team.length)} contributors in scope</p>
          </div>
        </div>
        ${renderTeamGridHtml(team, { pm: isPm() })}
      `;
    } catch (err) {
      renderErrorCard(container, err.message, () => renderLiveTeam(container, wsId));
    }
  }

  async function renderLiveDeveloperProfile(container, wsId, githubId) {
    renderSkeleton(container);
    try {
      let targetId = githubId;
      if (!targetId) {
        const team = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/team${buildQuery({ repo: selectedRepoId })}`);
        const mine = Array.isArray(team) ? (team.find((t) => t.login === me?.githubLogin) || team[0]) : null;
        if (!mine) {
          renderEmptyCard(container, "No profile data yet", "No GitHub activity recorded for your account in this workspace.");
          return;
        }
        targetId = mine.githubId;
      }
      const profile = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/developers/${encodeURIComponent(targetId)}/profile${buildQuery({ repo: selectedRepoId })}`);
      const h = profile.header;
      const avatar = safeAvatarUrl(h.avatarUrl);
      const initials = (h.displayName || h.login || "?").slice(0, 2).toUpperCase();
      container.innerHTML = `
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
            <button type="button" class="tab-btn active dev-tab-btn" data-tab="timeline">Activity Timeline (${profile.timeline?.items?.length || 0})</button>
            <button type="button" class="tab-btn dev-tab-btn" data-tab="prs">Pull Requests (${profile.pullRequests?.items?.length || 0})</button>
            <button type="button" class="tab-btn dev-tab-btn" data-tab="reviews">Reviews (${profile.reviews?.items?.length || 0})</button>
          </div>
        </div>
        <div class="profile-tab-pane" id="dev-tab-content">${renderActivityHtml(profile.timeline?.items || [])}</div>
      `;
      const bindPrButtons = () => {
        container.querySelectorAll(".pr-open-btn").forEach((btn) => {
          btn.addEventListener("click", () => openPrDrawer(wsId, btn.getAttribute("data-pr-id")));
        });
      };
      container.querySelectorAll(".dev-tab-btn").forEach((btn) => {
        btn.addEventListener("click", () => {
          container.querySelectorAll(".dev-tab-btn").forEach((b) => b.classList.remove("active"));
          btn.classList.add("active");
          const tab = btn.getAttribute("data-tab");
          const mount = container.querySelector("#dev-tab-content");
          if (tab === "timeline") mount.innerHTML = renderActivityHtml(profile.timeline?.items || []);
          else if (tab === "prs") {
            mount.innerHTML = renderPrRowsHtml(profile.pullRequests?.items || [], { viewMode: "card" });
            bindPrButtons();
          } else mount.innerHTML = renderReviewsHtml(profile.reviews?.items || []);
        });
      });
    } catch (err) {
      renderErrorCard(container, err.message, () => renderLiveDeveloperProfile(container, wsId, githubId));
    }
  }

  async function renderLivePullRequests(container, wsId) {
    renderSkeleton(container);
    const f = currentPrState.filters;
    try {
      const page = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/pull-requests${buildQuery({
        repo: selectedRepoId,
        state: f.state,
        author: f.author,
        q: f.q,
        from: f.from,
        to: f.to,
        limit: 25
      })}`);
      currentPrState = { ...mergeCursorPage([], page), viewMode: currentPrState.viewMode, filters: f };

      container.innerHTML = `
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:1rem;flex-wrap:wrap;gap:0.75rem;">
          <h2 style="font-size:1.25rem;font-weight:600;">Pull Requests</h2>
          <div class="view-switcher">
            <button type="button" class="view-switch-btn ${currentPrState.viewMode === "card" ? "active" : ""}" data-view="card">Cards</button>
            <button type="button" class="view-switch-btn ${currentPrState.viewMode === "table" ? "active" : ""}" data-view="table">Table</button>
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
            ${isPm() ? `<input type="text" id="pr-author-filter" class="form-control" placeholder="Author login" value="${escapeHtml(f.author)}">` : ""}
            <button type="submit" class="btn btn-primary">Filter</button>
          </form>
          <div class="mono muted" style="font-size:0.75rem;">Showing ${currentPrState.items.length} pull requests</div>
        </div>
        <div id="live-pr-list">${renderPrRowsHtml(currentPrState.items, { viewMode: currentPrState.viewMode })}</div>
        ${currentPrState.hasMore ? `<button type="button" class="btn btn-secondary" id="pr-load-more-btn" style="margin-top:0.75rem;">Load more</button>` : ""}
      `;

      const bindDrawer = () => {
        container.querySelectorAll(".pr-open-btn").forEach((btn) => {
          btn.addEventListener("click", () => openPrDrawer(wsId, btn.getAttribute("data-pr-id")));
        });
      };
      bindDrawer();

      container.querySelectorAll(".view-switch-btn").forEach((btn) => {
        btn.addEventListener("click", () => {
          currentPrState.viewMode = btn.getAttribute("data-view");
          container.querySelectorAll(".view-switch-btn").forEach((b) => b.classList.remove("active"));
          btn.classList.add("active");
          container.querySelector("#live-pr-list").innerHTML = renderPrRowsHtml(currentPrState.items, { viewMode: currentPrState.viewMode });
          bindDrawer();
        });
      });

      container.querySelector("#pr-filter-form")?.addEventListener("submit", (e) => {
        e.preventDefault();
        currentPrState.filters.state = container.querySelector("#pr-state-filter").value;
        currentPrState.filters.q = container.querySelector("#pr-q-filter").value.trim();
        const authorEl = container.querySelector("#pr-author-filter");
        currentPrState.filters.author = authorEl ? authorEl.value.trim() : "";
        renderLivePullRequests(container, wsId);
      });

      container.querySelector("#pr-load-more-btn")?.addEventListener("click", async () => {
        const next = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/pull-requests${buildQuery({
          repo: selectedRepoId,
          state: f.state,
          author: f.author,
          q: f.q,
          cursor: currentPrState.nextCursor,
          limit: 25
        })}`);
        currentPrState = { ...mergeCursorPage(currentPrState.items, next), viewMode: currentPrState.viewMode, filters: f };
        container.querySelector("#live-pr-list").innerHTML = renderPrRowsHtml(currentPrState.items, { viewMode: currentPrState.viewMode });
        bindDrawer();
        if (!currentPrState.hasMore) container.querySelector("#pr-load-more-btn")?.remove();
      });
    } catch (err) {
      renderErrorCard(container, err.message, () => renderLivePullRequests(container, wsId));
    }
  }

  async function openPrDrawer(wsId, prId) {
    const overlay = document.getElementById("pr-drawer-overlay");
    const body = document.getElementById("pr-drawer-content");
    const title = document.getElementById("pr-drawer-title");
    const repo = document.getElementById("pr-drawer-repo");
    if (!overlay || !body) return;
    overlay.style.display = "block";
    overlay.classList.add("open");
    body.innerHTML = `<div class="skeleton-box"></div>`;
    try {
      const detail = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/pull-requests/${encodeURIComponent(prId)}`);
      if (repo) repo.textContent = detail.repo?.fullName || "";
      if (title) title.textContent = `#${detail.number} ${detail.title}`;
      body.innerHTML = renderPrDrawerHtml(detail);
    } catch (err) {
      body.innerHTML = `<div class="state-card-sub">${escapeHtml(err.message)}</div>`;
    }
  }

  async function renderLiveSettings(container, wsId) {
    renderSkeleton(container);
    try {
      const s = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/settings`);
      container.innerHTML = `
        <div class="settings-form-grid">
          <div class="card" style="padding:1.5rem;">
            <h3 style="margin-bottom:1rem;">Flag Threshold Settings</h3>
            <form id="live-settings-form">
              ${settingInput("staleReviewDays", "Stale review days (1-90)", s.staleReviewDays, 1, 90)}
              ${settingInput("largePrLines", "Large PR lines (50-10000)", s.largePrLines, 50, 10000)}
              ${settingInput("quietDays", "Quiet contributor days (1-90)", s.quietDays, 1, 90)}
              ${settingInput("changesRequestedStaleDays", "Changes requested stale days (1-90)", s.changesRequestedStaleDays, 1, 90)}
              ${settingInput("bottleneckSharePercent", "Bottleneck share % (30-100)", s.bottleneckSharePercent, 30, 100)}
              ${settingInput("bottleneckMinReviews", "Bottleneck min reviews (1-1000)", s.bottleneckMinReviews, 1, 1000)}
              ${settingInput("bottleneckWindowDays", "Bottleneck window days (1-90)", s.bottleneckWindowDays, 1, 90)}
              <div id="settings-error" class="state-card-sub" style="color:var(--red);"></div>
              <button type="submit" class="btn btn-primary">Save Settings</button>
            </form>
          </div>
          <div class="privacy-callout-box">
            <div style="font-weight:800;font-size:0.9rem;margin-bottom:0.35rem;">RollCall Ethical Engineering Guarantee</div>
            <p style="font-size:0.82rem;color:var(--text-secondary);line-height:1.5;">
              "RollCall shows work signals, not productivity scores." RollCall does not rank engineers by commits or lines of code, measure keystrokes, or track screen time.
            </p>
          </div>
        </div>
      `;
      container.querySelector("#live-settings-form")?.addEventListener("submit", async (e) => {
        e.preventDefault();
        const errEl = container.querySelector("#settings-error");
        errEl.textContent = "";
        const body = {};
        ["staleReviewDays", "largePrLines", "quietDays", "changesRequestedStaleDays", "bottleneckSharePercent", "bottleneckMinReviews", "bottleneckWindowDays"].forEach((k) => {
          body[k] = Number(container.querySelector(`#setting-${k}`).value);
        });
        try {
          await api.patch(`/api/workspaces/${encodeURIComponent(wsId)}/settings`, body);
          showToast("Settings saved");
        } catch (err) {
          errEl.textContent = err.message;
        }
      });
    } catch (err) {
      renderErrorCard(container, err.message, () => renderLiveSettings(container, wsId));
    }
  }

  function settingInput(key, label, value, min, max) {
    return `
      <div class="settings-field-row">
        <label for="setting-${key}">${escapeHtml(label)}</label>
        <input type="number" id="setting-${key}" class="form-control" style="width:110px;" value="${escapeHtml(value)}" min="${min}" max="${max}">
      </div>
    `;
  }

  async function renderLiveOnboarding(container, wsId) {
    renderSkeleton(container);
    try {
      const [instResult, ingestResult, members, invites] = await Promise.allSettled([
        api.get(`/api/workspaces/${encodeURIComponent(wsId)}/github/installation`),
        api.get(`/api/workspaces/${encodeURIComponent(wsId)}/ingest/status`),
        api.get(`/api/workspaces/${encodeURIComponent(wsId)}/members`),
        api.get(`/api/workspaces/${encodeURIComponent(wsId)}/invites`)
      ]);

      const inst = instResult.status === "fulfilled" ? instResult.value : null;
      const ingest = ingestResult.status === "fulfilled" ? ingestResult.value : null;
      const memberList = members.status === "fulfilled" ? members.value : [];
      const inviteList = invites.status === "fulfilled" ? invites.value : [];

      let availableRepos = [];
      if (inst) {
        try {
          availableRepos = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/github/repos/available`);
        } catch {
          availableRepos = [];
        }
      }

      container.innerHTML = `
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
              Warnings: ${escapeHtml(ingest.warnings.join(", "))}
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
            ${renderMembersListHtml(memberList, { pm: isPm() })}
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
      `;

      container.querySelector("#connect-github-btn")?.addEventListener("click", async () => {
        const res = await api.post(`/api/workspaces/${encodeURIComponent(wsId)}/github/install-url`, {});
        if (isValidGitHubInstallUrl(res?.url)) {
          window.location.assign(res.url);
        } else {
          showToast("Unable to start GitHub App installation.");
        }
      });

      container.querySelector("#tracked-repos-form")?.addEventListener("submit", async (e) => {
        e.preventDefault();
        const ids = Array.from(container.querySelectorAll("input[name='repoId']:checked")).map((el) => Number(el.value));
        await api.put(`/api/workspaces/${encodeURIComponent(wsId)}/github/repos/tracked`, { githubRepoIds: ids });
        await loadTrackedRepos();
        renderLiveScopeSwitcher();
        showToast("Tracked repositories updated");
      });

      container.querySelector("#start-backfill-btn")?.addEventListener("click", async () => {
        await api.post(`/api/workspaces/${encodeURIComponent(wsId)}/github/backfill`, {});
        pollBackfill(container, wsId);
      });

      container.querySelector("#create-invite-form")?.addEventListener("submit", async (e) => {
        e.preventDefault();
        const errEl = container.querySelector("#invite-form-error");
        errEl.textContent = "";
        const role = container.querySelector("#invite-role").value;
        const githubLogin = container.querySelector("#invite-login").value.trim() || null;
        const label = container.querySelector("#invite-label").value.trim() || null;
        if (!githubLogin && !window.confirm("Anyone with this link can join. Continue?")) {
          return;
        }
        try {
          const created = await api.post(`/api/workspaces/${encodeURIComponent(wsId)}/invites`, { role, githubLogin, label });
          const recipient = created.label || (created.githubLogin ? `@${created.githubLogin}` : "the recipient");
          const box = container.querySelector("#created-invite-box");
          box.innerHTML = `
            <div class="settings-field-desc" style="margin-top:0.5rem;">Share this only with ${escapeHtml(recipient)}</div>
            <div class="invite-link-box">
              <input type="text" readonly value="${escapeHtml(created.acceptUrl)}" id="invite-accept-url-input">
              <button type="button" class="btn btn-secondary" id="copy-invite-btn">Copy</button>
            </div>
          `;
          box.querySelector("#copy-invite-btn")?.addEventListener("click", () => {
            navigator.clipboard?.writeText(created.acceptUrl);
            showToast("Invite link copied");
          });
          const refreshed = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/invites`);
          const pendingMount = container.querySelector("#pending-invites-mount");
          if (pendingMount) {
            pendingMount.innerHTML = renderPendingInvitesHtml(refreshed);
            bindRevokeButtons();
          }
        } catch (err) {
          errEl.textContent = err.message;
        }
      });

      const bindRevokeButtons = () => {
        container.querySelectorAll(".revoke-invite-btn").forEach((btn) => {
          btn.addEventListener("click", async () => {
            if (!window.confirm("Revoke this pending invite?")) return;
            const inviteId = btn.getAttribute("data-invite-id");
            await api.del(`/api/workspaces/${encodeURIComponent(wsId)}/invites/${encodeURIComponent(inviteId)}`);
            showToast("Invite revoked");
            renderLiveOnboarding(container, wsId);
          });
        });
      };
      bindRevokeButtons();

      container.querySelectorAll(".member-role-select").forEach((sel) => {
        sel.addEventListener("change", async () => {
          const memberId = sel.getAttribute("data-member-id");
          const newRole = sel.value;
          const errEl = container.querySelector("#member-action-error");
          errEl.textContent = "";
          if (!window.confirm(`Change this member's role to ${newRole}?`)) {
            renderLiveOnboarding(container, wsId);
            return;
          }
          try {
            await api.patch(`/api/workspaces/${encodeURIComponent(wsId)}/members/${encodeURIComponent(memberId)}`, { role: newRole });
            showToast("Member role updated");
            renderLiveOnboarding(container, wsId);
          } catch (err) {
            errEl.textContent = err.message;
            renderLiveOnboarding(container, wsId);
          }
        });
      });

      container.querySelectorAll(".remove-member-btn").forEach((btn) => {
        btn.addEventListener("click", async () => {
          const memberId = btn.getAttribute("data-member-id");
          const errEl = container.querySelector("#member-action-error");
          errEl.textContent = "";
          if (!window.confirm("Remove this member from the workspace?")) return;
          try {
            await api.del(`/api/workspaces/${encodeURIComponent(wsId)}/members/${encodeURIComponent(memberId)}`);
            showToast("Member removed");
            renderLiveOnboarding(container, wsId);
          } catch (err) {
            errEl.textContent = err.message;
          }
        });
      });
    } catch (err) {
      renderErrorCard(container, err.message, () => renderLiveOnboarding(container, wsId));
    }
  }

  async function pollBackfill(container, wsId) {
    const statusBox = container.querySelector("#backfill-status-box");
    try {
      const job = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/github/backfill`);
      if (statusBox) statusBox.textContent = `Backfill status: ${job.status}`;
      if (job.status === "RUNNING") {
        backfillPollTimer = setTimeout(() => pollBackfill(container, wsId), 2000);
      } else {
        await loadTrackedRepos();
        renderLiveScopeSwitcher();
        showToast(`Backfill finished: ${job.status}`);
      }
    } catch (err) {
      if (statusBox) statusBox.textContent = err.message;
    }
  }

  async function renderLiveReports(container, wsId) {
    renderSkeleton(container);
    try {
      const standup = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/standup${buildQuery({ repo: selectedRepoId })}`);
      container.innerHTML = `
        <div class="standup-digest-card">
          <div class="standup-digest-header">
            <div>
              <h2 class="card-title">Daily Standup Digest</h2>
              <span class="muted" style="font-size:0.75rem;">Auto-compiled from GitHub activity</span>
            </div>
            <button type="button" class="btn btn-primary" id="reports-copy-slack-btn">Copy for Slack</button>
          </div>
          ${renderStandupHtml(standup)}
        </div>
        <div class="state-card">
          <div class="state-card-title">Custom Reports — Coming soon</div>
          <div class="state-card-sub">Automated report generation is planned for a future milestone.</div>
        </div>
      `;
      container.querySelector("#reports-copy-slack-btn")?.addEventListener("click", () => copyStandupText(standup));
    } catch (err) {
      renderErrorCard(container, err.message, () => renderLiveReports(container, wsId));
    }
  }

  return { bootstrap, handleLiveRoute };
}
