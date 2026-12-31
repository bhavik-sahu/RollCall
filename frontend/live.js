import { createApiClient, ApiError } from "./api.js";
import { escapeHtml, safeAvatarUrl } from "./sanitize.js";
import { mergeCursorPage, buildQuery } from "./pagination.js";
import { createDemoFetch } from "./demo-data.js";
import { buildRcDropdownHtml, bindRcDropdown } from "./dropdown.js";
import {
  toDashboardViewModel,
  toDeveloperProfileViewModel,
  toOnboardingViewModel,
  toPullRequestsViewModel,
  toReportsViewModel,
  toSettingsViewModel,
  toTeamViewModel
} from "./adapters.js";
import {
  renderComingSoonViewHtml,
  renderCreateWorkspaceViewHtml,
  renderDashboardViewHtml,
  renderDeveloperProfileViewHtml,
  renderEmptyViewHtml,
  renderErrorViewHtml,
  renderFlagsHtml,
  renderInviteAcceptPromptHtml,
  renderLoginViewHtml,
  renderOnboardingViewHtml,
  renderPendingInvitesHtml,
  renderPrDrawerHtml,
  renderPrRowsHtml,
  renderPullRequestsViewHtml,
  renderReportsViewHtml,
  renderReviewsHtml,
  renderSettingsViewHtml,
  renderSidebarNavHtml,
  renderSkeletonViewHtml,
  renderTeamViewHtml,
  renderActivityHtml
} from "./templates.js";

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

export function createLiveApp({ demoMode = false, fetchFn = null } = {}) {
  const inviteStorage = createInviteStorage();
  const demoStub = demoMode ? createDemoFetch("PM") : null;
  const activeFetchFn = fetchFn || (demoStub ? demoStub.fetch : undefined);

  let me = null;
  let workspaces = [];
  let activeWorkspace = null;
  let trackedRepos = [];
  let selectedRepoId = "all";
  let currentPrState = { items: [], nextCursor: null, hasMore: false, viewMode: "card", filters: { state: "open", author: "", q: "" } };
  let currentActivityState = { items: [], nextCursor: null, hasMore: false };
  let currentFlagsState = { items: [], nextCursor: null, hasMore: false };
  let activeDeveloperTab = "timeline";
  let activeDeveloperId = null;
  let skipSkeletonOnce = false;
  let backfillPollTimer = null;

  function maybeShowSkeleton(container) {
    if (skipSkeletonOnce) {
      skipSkeletonOnce = false;
      return;
    }
    container.innerHTML = renderSkeletonViewHtml();
  }

  const api = createApiClient({
    fetchFn: activeFetchFn,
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

  function showToast(message, type = "info") {
    const container = document.getElementById("toast-container");
    if (!container) return;
    while (container.children.length >= 3) {
      container.firstElementChild?.remove();
    }
    const el = document.createElement("div");
    el.className = type === "success" ? "toast toast-success" : (type === "error" ? "toast toast-error" : "toast");
    const dot = document.createElement("span");
    dot.className = "toast-dot";
    const text = document.createElement("span");
    text.textContent = message;
    el.appendChild(dot);
    el.appendChild(text);
    container.appendChild(el);
    setTimeout(() => {
      el.classList.add("toast-leaving");
      setTimeout(() => el.remove(), 220);
    }, 3000);
  }

  async function withButtonFeedback(btn, pendingText, fn) {
    if (!btn) return fn();
    const origText = btn.textContent;
    btn.disabled = true;
    btn.classList.add("is-loading");
    if (pendingText) btn.textContent = pendingText;
    try {
      return await fn();
    } finally {
      btn.disabled = false;
      btn.classList.remove("is-loading");
      btn.textContent = origText;
    }
  }

  function renderErrorCard(container, message, onRetry) {
    container.innerHTML = renderErrorViewHtml({ message, retryable: Boolean(onRetry) });
    if (onRetry) {
      container.querySelector("#live-retry-btn")?.addEventListener("click", onRetry);
    }
  }

  function renderShellChrome() {
    const demoBadge = document.getElementById("demo-data-badge");
    if (demoBadge) demoBadge.style.display = demoMode ? "inline-flex" : "none";
    const roleSwitcher = document.getElementById("role-switcher-container");
    if (roleSwitcher) roleSwitcher.style.display = demoMode ? "flex" : "none";
    const brandSub = document.getElementById("brand-sub");
    if (brandSub) brandSub.textContent = demoMode ? "Demo data" : "Work Visibility";
    const footerNote = document.getElementById("footer-mode-note");
    if (footerNote) footerNote.textContent = demoMode ? "Demo mode — showing mock data." : "Work signals, not productivity scores.";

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

    const nav = document.getElementById("nav-menu");
    if (nav) {
      const hash = window.location.hash.split("?")[0] || "#/dashboard";
      nav.innerHTML = activeWorkspace ? renderSidebarNavHtml({ pm: isPm(), activeRoute: hash }) : "";
    }
    renderScopeSwitcher();
  }

  function renderScopeSwitcher() {
    const mount = document.getElementById("global-scope-mount");
    if (!mount) return;
    if (!activeWorkspace) {
      mount.innerHTML = "";
      return;
    }
    const items = [
      { value: "all", label: `All repos (${trackedRepos.length})` },
      ...trackedRepos.map((r) => ({ value: r.id, label: r.fullName }))
    ];
    mount.innerHTML = buildRcDropdownHtml({
      id: "global-scope-select",
      selected: selectedRepoId,
      monoTrigger: true,
      title: "Select Global Repository Scope",
      items
    });
    bindRcDropdown("global-scope-select", (val) => {
      selectedRepoId = val;
      const label = val === "all"
        ? "All repos"
        : (trackedRepos.find((r) => r.id === val)?.fullName || val);
      showToast(`Global Scope set to: ${label}`, "success");
      skipSkeletonOnce = true;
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

  async function loadSessionAndRender() {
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
  }

  async function bootstrap() {
    const logoutBtn = document.getElementById("logout-btn");
    if (logoutBtn) {
      logoutBtn.addEventListener("click", async () => {
        if (demoMode) {
          const url = new URL(window.location.href);
          url.searchParams.delete("demo");
          url.hash = "#/login";
          window.location.href = url.toString();
          return;
        }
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

    if (demoMode && demoStub) {
      const pmBtn = document.getElementById("role-btn-pm");
      const devBtn = document.getElementById("role-btn-dev");
      const switchDemoRole = async (nextRole) => {
        demoStub.setRole(nextRole);
        pmBtn?.classList.toggle("active", nextRole === "PM");
        devBtn?.classList.toggle("active", nextRole === "DEVELOPER");
        await loadSessionAndRender();
      };
      pmBtn?.addEventListener("click", () => switchDemoRole("PM"));
      devBtn?.addEventListener("click", () => switchDemoRole("DEVELOPER"));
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
      await loadSessionAndRender();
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
    container.innerHTML = renderLoginViewHtml({ loginError: Boolean(params.get("error")) });
    container.querySelector("#view-demo-btn")?.addEventListener("click", () => {
      const url = new URL(window.location.href);
      url.searchParams.set("demo", "1");
      url.hash = "#/dashboard";
      window.location.href = url.toString();
    });
  }

  function renderCreateWorkspaceScreen(container) {
    container.innerHTML = renderCreateWorkspaceViewHtml();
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
      container.innerHTML = renderInviteAcceptPromptHtml();
      return;
    }
    container.innerHTML = renderSkeletonViewHtml();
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
      showToast("Joined workspace", "success");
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

    const nav = document.getElementById("nav-menu");
    if (nav) nav.innerHTML = renderSidebarNavHtml({ pm: isPm(), activeRoute: route });
    const wsId = getWorkspaceId();

    switch (route) {
      case "#/dashboard":
        await renderDashboard(container, wsId);
        break;
      case "#/team":
        await renderTeam(container, wsId);
        break;
      case "#/developer": {
        const params = new URLSearchParams(queryStr || "");
        await renderDeveloperProfile(container, wsId, params.get("githubId"));
        break;
      }
      case "#/prs":
        await renderPullRequests(container, wsId);
        break;
      case "#/onboarding":
        await renderOnboarding(container, wsId);
        break;
      case "#/settings":
        await renderSettings(container, wsId);
        break;
      case "#/reports":
        await renderReports(container, wsId);
        break;
      case "#/tasks":
        container.innerHTML = renderComingSoonViewHtml({ title: "Tasks Board", subtitle: "Jira integration", feature: "Jira Tasks" });
        break;
      case "#/calendar":
        container.innerHTML = renderComingSoonViewHtml({ title: "Calendar & Availability", subtitle: "Schedule integration", feature: "Calendar & Availability" });
        break;
      default:
        await renderDashboard(container, wsId);
        break;
    }
  }

  async function renderDashboard(container, wsId) {
    maybeShowSkeleton(container);
    const repoQuery = buildQuery({ repo: selectedRepoId });
    try {
      const [summary, flagsPage, standup, activityPage, repoSummaries] = await Promise.all([
        api.get(`/api/workspaces/${encodeURIComponent(wsId)}/summary${repoQuery}`),
        api.get(`/api/workspaces/${encodeURIComponent(wsId)}/flags${repoQuery}`),
        api.get(`/api/workspaces/${encodeURIComponent(wsId)}/standup${repoQuery}`),
        api.get(`/api/workspaces/${encodeURIComponent(wsId)}/activity${buildQuery({ repo: selectedRepoId, limit: 25 })}`),
        isPm() ? api.get(`/api/workspaces/${encodeURIComponent(wsId)}/repos/summary${repoQuery}`) : Promise.resolve([])
      ]);
      currentFlagsState = mergeCursorPage([], flagsPage);
      currentActivityState = mergeCursorPage([], activityPage);

      const scopeLabel = selectedRepoId === "all"
        ? `${trackedRepos.length} repositories`
        : (trackedRepos.find((r) => r.id === selectedRepoId)?.fullName || "Selected repository");

      const vm = toDashboardViewModel({
        workspaceName: activeWorkspace?.workspaceName,
        scopeLabel,
        summary,
        flags: currentFlagsState.items,
        standup,
        activity: currentActivityState.items,
        hasMoreActivity: currentActivityState.hasMore,
        repoSummaries,
        pm: isPm()
      });
      container.innerHTML = renderDashboardViewHtml(vm);

      bindFlagButtons(container, wsId);
      container.querySelectorAll(".pr-open-btn").forEach((btn) => {
        btn.addEventListener("click", () => openPrDrawer(wsId, btn.getAttribute("data-pr-id")));
      });
      container.querySelector("#copy-standup-btn")?.addEventListener("click", () => copyStandupText(standup));
      container.querySelector("#load-more-activity-btn")?.addEventListener("click", async (e) => {
        const btn = e.currentTarget;
        try {
          await withButtonFeedback(btn, "Loading...", async () => {
            const nextPage = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/activity${buildQuery({ repo: selectedRepoId, cursor: currentActivityState.nextCursor, limit: 25 })}`);
            currentActivityState = mergeCursorPage(currentActivityState.items, nextPage);
            container.querySelector("#live-activity-list").innerHTML = renderActivityHtml(currentActivityState.items);
            if (!currentActivityState.hasMore) btn.remove();
          });
        } catch (err) {
          showToast(err.message, "error");
        }
      });
    } catch (err) {
      renderErrorCard(container, err.message, () => renderDashboard(container, wsId));
    }
  }

  function bindFlagButtons(container, wsId) {
    const flagsListEl = container.querySelector("#live-flags-list");
    if (!flagsListEl) return;
    flagsListEl.querySelectorAll(".flag-dismiss-btn").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const rule = btn.getAttribute("data-rule");
        const subjectKey = btn.getAttribute("data-key");
        const isDismissed = btn.getAttribute("data-dismissed") === "1";
        const itemEl = btn.closest(".attention-item");
        if (itemEl) {
          itemEl.style.maxHeight = `${itemEl.scrollHeight}px`;
          itemEl.style.overflow = "hidden";
          void itemEl.offsetHeight;
          itemEl.classList.add("is-removing");
        }
        try {
          await withButtonFeedback(btn, isDismissed ? "Restoring..." : "Dismissing...", () => Promise.all([
            isDismissed
              ? api.del(`/api/workspaces/${encodeURIComponent(wsId)}/flags/dismiss`, { rule, subjectKey })
              : api.post(`/api/workspaces/${encodeURIComponent(wsId)}/flags/dismiss`, { rule, subjectKey }),
            new Promise((r) => setTimeout(r, 260))
          ]));
          currentFlagsState.items = currentFlagsState.items.filter(
            (f) => !(f.rule === rule && f.subject?.key === subjectKey)
          );
          itemEl?.remove();
          if (currentFlagsState.items.length === 0) {
            flagsListEl.innerHTML = renderFlagsHtml([], { pm: isPm() });
          }
          const heading = container.querySelector(".attention-card .card-title");
          if (heading) heading.textContent = `Needs Attention (${currentFlagsState.items.length})`;
          showToast(isDismissed ? "Flag restored" : "Flag dismissed", "success");
        } catch (err) {
          if (itemEl) {
            itemEl.classList.remove("is-removing");
            itemEl.style.maxHeight = "";
            itemEl.style.overflow = "";
          }
          showToast(err.message, "error");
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
    showToast("Standup copied for Slack", "success");
  }

  async function renderTeam(container, wsId) {
    maybeShowSkeleton(container);
    try {
      const team = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/team${buildQuery({ repo: selectedRepoId })}`);
      container.innerHTML = renderTeamViewHtml(toTeamViewModel({ team, pm: isPm() }));
    } catch (err) {
      renderErrorCard(container, err.message, () => renderTeam(container, wsId));
    }
  }

  async function renderDeveloperProfile(container, wsId, githubId) {
    maybeShowSkeleton(container);
    try {
      let targetId = githubId;
      if (!targetId) {
        const team = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/team${buildQuery({ repo: selectedRepoId })}`);
        const mine = Array.isArray(team) ? (team.find((t) => t.login === me?.githubLogin) || team[0]) : null;
        if (!mine) {
          container.innerHTML = renderEmptyViewHtml({ title: "No profile data yet", subtitle: "No GitHub activity recorded for your account in this workspace." });
          return;
        }
        targetId = mine.githubId;
      }
      if (String(targetId) !== String(activeDeveloperId)) {
        activeDeveloperId = String(targetId);
        activeDeveloperTab = "timeline";
      }
      const profile = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/developers/${encodeURIComponent(targetId)}/profile${buildQuery({ repo: selectedRepoId })}`);
      const vm = toDeveloperProfileViewModel({ profile });
      container.innerHTML = renderDeveloperProfileViewHtml(vm);
      const bindPrButtons = () => {
        container.querySelectorAll(".pr-open-btn").forEach((btn) => {
          btn.addEventListener("click", (e) => {
            if (e.target.closest(".pr-github-link")) return;
            openPrDrawer(wsId, btn.getAttribute("data-pr-id"));
          });
        });
      };
      const applyDeveloperTab = (tab) => {
        activeDeveloperTab = tab;
        container.querySelectorAll(".dev-tab-btn").forEach((b) => {
          b.classList.toggle("active", b.getAttribute("data-tab") === tab);
        });
        const mount = container.querySelector("#dev-tab-content");
        if (!mount) return;
        if (tab === "timeline") mount.innerHTML = renderActivityHtml(vm.timeline);
        else if (tab === "prs") {
          mount.innerHTML = renderPrRowsHtml(vm.pullRequests, { viewMode: "card" });
          bindPrButtons();
        } else mount.innerHTML = renderReviewsHtml(vm.reviews);
      };
      if (activeDeveloperTab !== "timeline") {
        applyDeveloperTab(activeDeveloperTab);
      }
      container.querySelectorAll(".dev-tab-btn").forEach((btn) => {
        btn.addEventListener("click", () => applyDeveloperTab(btn.getAttribute("data-tab")));
      });
    } catch (err) {
      renderErrorCard(container, err.message, () => renderDeveloperProfile(container, wsId, githubId));
    }
  }

  async function renderPullRequests(container, wsId) {
    maybeShowSkeleton(container);
    const f = currentPrState.filters;
    try {
      const page = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/pull-requests${buildQuery({
        repo: selectedRepoId, state: f.state, author: f.author, q: f.q, limit: 25
      })}`);
      currentPrState = { ...mergeCursorPage([], page), viewMode: currentPrState.viewMode, filters: f };
      container.innerHTML = renderPullRequestsViewHtml(toPullRequestsViewModel({
        items: currentPrState.items, hasMore: currentPrState.hasMore, viewMode: currentPrState.viewMode, filters: f, pm: isPm()
      }));

      const bindDrawer = () => {
        container.querySelectorAll(".pr-open-btn").forEach((btn) => {
          btn.addEventListener("click", (e) => {
            if (e.target.closest(".pr-github-link")) return;
            openPrDrawer(wsId, btn.getAttribute("data-pr-id"));
          });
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
        renderPullRequests(container, wsId);
      });

      container.querySelector("#pr-load-more-btn")?.addEventListener("click", async (e) => {
        const btn = e.currentTarget;
        try {
          await withButtonFeedback(btn, "Loading...", async () => {
            const next = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/pull-requests${buildQuery({
              repo: selectedRepoId, state: f.state, author: f.author, q: f.q, cursor: currentPrState.nextCursor, limit: 25
            })}`);
            currentPrState = { ...mergeCursorPage(currentPrState.items, next), viewMode: currentPrState.viewMode, filters: f };
            container.querySelector("#live-pr-list").innerHTML = renderPrRowsHtml(currentPrState.items, { viewMode: currentPrState.viewMode });
            bindDrawer();
            if (!currentPrState.hasMore) btn.remove();
          });
        } catch (err) {
          showToast(err.message, "error");
        }
      });
    } catch (err) {
      renderErrorCard(container, err.message, () => renderPullRequests(container, wsId));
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

  async function renderSettings(container, wsId) {
    container.innerHTML = renderSkeletonViewHtml();
    try {
      const s = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/settings`);
      container.innerHTML = renderSettingsViewHtml(toSettingsViewModel({ settings: s, pm: isPm() }));
      container.querySelector("#live-settings-form")?.addEventListener("submit", async (e) => {
        e.preventDefault();
        const errEl = container.querySelector("#settings-error");
        const submitBtn = e.currentTarget.querySelector("button[type='submit']");
        errEl.textContent = "";
        const body = {};
        ["staleReviewDays", "largePrLines", "quietDays", "changesRequestedStaleDays", "bottleneckSharePercent", "bottleneckMinReviews", "bottleneckWindowDays"].forEach((k) => {
          body[k] = Number(container.querySelector(`#setting-${k}`).value);
        });
        try {
          await withButtonFeedback(submitBtn, "Saving...", async () => {
            await api.patch(`/api/workspaces/${encodeURIComponent(wsId)}/settings`, body);
          });
          showToast("Settings saved", "success");
        } catch (err) {
          errEl.textContent = err.message;
          showToast(err.message, "error");
        }
      });
    } catch (err) {
      renderErrorCard(container, err.message, () => renderSettings(container, wsId));
    }
  }

  async function renderOnboarding(container, wsId) {
    container.innerHTML = renderSkeletonViewHtml();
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

      container.innerHTML = renderOnboardingViewHtml(toOnboardingViewModel({
        inst, ingest, availableRepos, memberList, inviteList, pm: isPm()
      }));

      container.querySelector("#connect-github-btn")?.addEventListener("click", async (e) => {
        const btn = e.currentTarget;
        try {
          await withButtonFeedback(btn, "Connecting...", async () => {
            const res = await api.post(`/api/workspaces/${encodeURIComponent(wsId)}/github/install-url`, {});
            if (isValidGitHubInstallUrl(res?.url)) window.location.assign(res.url);
            else showToast("Unable to start GitHub App installation.", "error");
          });
        } catch (err) {
          showToast(err.message, "error");
        }
      });

      container.querySelector("#tracked-repos-form")?.addEventListener("submit", async (e) => {
        e.preventDefault();
        const submitBtn = e.currentTarget.querySelector("button[type='submit']");
        const ids = Array.from(container.querySelectorAll("input[name='repoId']:checked")).map((el) => Number(el.value));
        try {
          await withButtonFeedback(submitBtn, "Saving...", async () => {
            await api.put(`/api/workspaces/${encodeURIComponent(wsId)}/github/repos/tracked`, { githubRepoIds: ids });
            await loadTrackedRepos();
            renderScopeSwitcher();
          });
          showToast("Tracked repositories updated", "success");
        } catch (err) {
          showToast(err.message, "error");
        }
      });

      container.querySelector("#start-backfill-btn")?.addEventListener("click", async (e) => {
        const btn = e.currentTarget;
        try {
          await withButtonFeedback(btn, "Starting...", async () => {
            await api.post(`/api/workspaces/${encodeURIComponent(wsId)}/github/backfill`, {});
          });
          showToast("Backfill started", "success");
          pollBackfill(container, wsId);
        } catch (err) {
          showToast(err.message, "error");
        }
      });

      const bindRevokeButtons = () => {
        container.querySelectorAll(".revoke-invite-btn").forEach((btn) => {
          btn.addEventListener("click", async () => {
            if (!window.confirm("Revoke this pending invite?")) return;
            const inviteId = btn.getAttribute("data-invite-id");
            try {
              await withButtonFeedback(btn, "Revoking...", async () => {
                await api.del(`/api/workspaces/${encodeURIComponent(wsId)}/invites/${encodeURIComponent(inviteId)}`);
              });
              showToast("Invite revoked", "success");
              renderOnboarding(container, wsId);
            } catch (err) {
              showToast(err.message, "error");
            }
          });
        });
      };
      bindRevokeButtons();

      container.querySelector("#create-invite-form")?.addEventListener("submit", async (e) => {
        e.preventDefault();
        const errEl = container.querySelector("#invite-form-error");
        const submitBtn = e.currentTarget.querySelector("button[type='submit']");
        errEl.textContent = "";
        const role = container.querySelector("#invite-role").value;
        const githubLogin = container.querySelector("#invite-login").value.trim() || null;
        const label = container.querySelector("#invite-label").value.trim() || null;
        if (!githubLogin && !window.confirm("Anyone with this link can join. Continue?")) return;
        try {
          const created = await withButtonFeedback(submitBtn, "Creating...", async () => {
            return api.post(`/api/workspaces/${encodeURIComponent(wsId)}/invites`, { role, githubLogin, label });
          });
          showToast("Invite created", "success");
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
            showToast("Invite link copied", "success");
          });
          const refreshed = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/invites`);
          const pendingMount = container.querySelector("#pending-invites-mount");
          if (pendingMount) {
            pendingMount.innerHTML = renderPendingInvitesHtml(refreshed);
            bindRevokeButtons();
          }
        } catch (err) {
          errEl.textContent = err.message;
          showToast(err.message, "error");
        }
      });

      container.querySelectorAll(".member-role-select").forEach((sel) => {
        sel.addEventListener("change", async () => {
          const memberId = sel.getAttribute("data-member-id");
          const newRole = sel.value;
          const errEl = container.querySelector("#member-action-error");
          errEl.textContent = "";
          if (!window.confirm(`Change this member's role to ${newRole}?`)) {
            renderOnboarding(container, wsId);
            return;
          }
          try {
            await api.patch(`/api/workspaces/${encodeURIComponent(wsId)}/members/${encodeURIComponent(memberId)}`, { role: newRole });
            showToast("Member role updated", "success");
            renderOnboarding(container, wsId);
          } catch (err) {
            errEl.textContent = err.message;
            showToast(err.message, "error");
            renderOnboarding(container, wsId);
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
            await withButtonFeedback(btn, "Removing...", async () => {
              await api.del(`/api/workspaces/${encodeURIComponent(wsId)}/members/${encodeURIComponent(memberId)}`);
            });
            showToast("Member removed", "success");
            renderOnboarding(container, wsId);
          } catch (err) {
            errEl.textContent = err.message;
            showToast(err.message, "error");
          }
        });
      });
    } catch (err) {
      renderErrorCard(container, err.message, () => renderOnboarding(container, wsId));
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
        renderScopeSwitcher();
        showToast(`Backfill finished: ${job.status}`, job.status === "COMPLETED" ? "success" : "error");
      }
    } catch (err) {
      if (statusBox) statusBox.textContent = err.message;
    }
  }

  async function renderReports(container, wsId) {
    maybeShowSkeleton(container);
    try {
      const standup = await api.get(`/api/workspaces/${encodeURIComponent(wsId)}/standup${buildQuery({ repo: selectedRepoId })}`);
      container.innerHTML = renderReportsViewHtml(toReportsViewModel({ standup }));
      container.querySelector("#reports-copy-slack-btn")?.addEventListener("click", () => copyStandupText(standup));
    } catch (err) {
      renderErrorCard(container, err.message, () => renderReports(container, wsId));
    }
  }

  return { bootstrap, handleLiveRoute };
}
