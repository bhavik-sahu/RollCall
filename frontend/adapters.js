/**
 * View-model adapters: map API responses (real or demo-fetch) into one canonical
 * view-model shape consumed by pure template functions in templates.js.
 */

export function toDashboardViewModel({
  workspaceName,
  scopeLabel,
  summary = {},
  flags = [],
  standup = {},
  activity = [],
  hasMoreActivity = false,
  repoSummaries = [],
  pm = false
}) {
  return {
    workspaceName: workspaceName || "RollCall",
    scopeLabel: scopeLabel || "All repositories",
    pm: Boolean(pm),
    summary,
    flags,
    standup,
    activity,
    hasMoreActivity: Boolean(hasMoreActivity),
    repoSummaries: pm && Array.isArray(repoSummaries) ? repoSummaries : []
  };
}

export function toTeamViewModel({ team = [], pm = false } = {}) {
  return {
    pm: Boolean(pm),
    count: Array.isArray(team) ? team.length : 0,
    members: Array.isArray(team) ? team : []
  };
}

export function toDeveloperProfileViewModel({ profile } = {}) {
  const header = profile?.header || {};
  return {
    header,
    timeline: profile?.timeline?.items || [],
    pullRequests: profile?.pullRequests?.items || [],
    reviews: profile?.reviews?.items || []
  };
}

export function toPullRequestsViewModel({ items = [], hasMore = false, viewMode = "card", filters = {}, pm = false } = {}) {
  return {
    items,
    hasMore: Boolean(hasMore),
    viewMode: viewMode === "table" ? "table" : "card",
    filters: {
      state: filters.state || "open",
      author: filters.author || "",
      q: filters.q || ""
    },
    pm: Boolean(pm)
  };
}

export function toSettingsViewModel({ settings = {}, pm = false } = {}) {
  return {
    pm: Boolean(pm),
    settings
  };
}

export function toOnboardingViewModel({ inst = null, ingest = null, availableRepos = [], memberList = [], inviteList = [], pm = false } = {}) {
  return {
    pm: Boolean(pm),
    inst,
    ingest,
    availableRepos: Array.isArray(availableRepos) ? availableRepos : [],
    memberList: Array.isArray(memberList) ? memberList : [],
    inviteList: Array.isArray(inviteList) ? inviteList : []
  };
}

export function toReportsViewModel({ standup = {} } = {}) {
  return { standup };
}
