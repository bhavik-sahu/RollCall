import test from "node:test";
import assert from "node:assert/strict";
import { createLiveApp } from "../live.js";

function createFakeDom(initialSearch = "", initialHash = "#/dashboard") {
  const elements = new Map();
  const docListeners = new Map();
  const winListeners = new Map();
  const storageMap = new Map();

  function makeEl(id) {
    return {
      id,
      innerHTML: "",
      textContent: "",
      value: "",
      style: {},
      classList: { add() {}, remove() {}, toggle() {} },
      setAttribute() {},
      getAttribute() { return null; },
      addEventListener() {},
      querySelector() { return makeEl("child"); },
      querySelectorAll() { return []; },
      appendChild() {},
      contains() { return false; }
    };
  }

  for (const id of [
    "app-view", "nav-menu", "global-scope-mount", "workspace-picker-mount",
    "waking-up-banner", "demo-data-badge", "role-switcher-container",
    "brand-sub", "footer-mode-note", "footer-repos-summary",
    "user-name-display", "user-role-badge", "user-avatar-sm",
    "ws-name-display", "ws-icon", "sidebar-team-label",
    "logout-btn", "pr-drawer-close", "global-search-input",
    "theme-toggle", "mobile-sidebar-open", "mobile-sidebar-close",
    "sidebar", "pr-drawer-overlay", "task-drawer-overlay",
    "generic-modal-overlay", "toast-container",
    "role-btn-pm", "role-btn-dev", "dev-select-mount",
    "task-drawer-close", "pr-drawer-repo", "pr-drawer-title", "pr-drawer-content",
    "task-drawer-key", "task-drawer-title", "task-drawer-content",
    "generic-modal-box", "search-results-dropdown"
  ]) {
    elements.set(id, makeEl(id));
  }

  const fakeDoc = {
    cookie: "XSRF-TOKEN=smoke-xsrf",
    documentElement: { setAttribute() {}, getAttribute() { return "dark"; } },
    getElementById: (id) => elements.get(id) || null,
    querySelector: () => makeEl("qs"),
    querySelectorAll: () => [],
    createElement: (tag) => makeEl(tag),
    addEventListener: (ev, fn) => {
      if (!docListeners.has(ev)) docListeners.set(ev, []);
      docListeners.get(ev).push(fn);
    }
  };

  const fakeWin = {
    location: {
      search: initialSearch,
      hash: initialHash,
      href: `https://rollcall.example.com/${initialSearch}${initialHash}`,
      assign() {}
    },
    history: {
      replaceState(_s, _t, url) {
        if (typeof url === "string" && url.startsWith("#")) {
          fakeWin.location.hash = url;
        }
      }
    },
    addEventListener: (ev, fn) => {
      if (!winListeners.has(ev)) winListeners.set(ev, []);
      winListeners.get(ev).push(fn);
    },
    dispatchEvent: (ev) => {
      for (const fn of winListeners.get(ev.type) || []) {
        fn(ev);
      }
    }
  };

  const fakeStorage = {
    getItem: (k) => (storageMap.has(k) ? storageMap.get(k) : null),
    setItem: (k, v) => storageMap.set(k, String(v)),
    removeItem: (k) => storageMap.delete(k)
  };

  return { elements, fakeDoc, fakeWin, fakeStorage, winListeners };
}

test("smoke test: live bootstrap handles 401 and 200 without throwing", async () => {
  const { elements, fakeDoc, fakeWin, fakeStorage } = createFakeDom("", "#/dashboard");
  const origDoc = globalThis.document;
  const origWin = globalThis.window;
  const origSession = globalThis.sessionStorage;
  const origFetch = globalThis.fetch;

  globalThis.document = fakeDoc;
  globalThis.window = fakeWin;
  globalThis.sessionStorage = fakeStorage;

  try {
    // 1) /api/me returns 401 -> renders login screen
    globalThis.fetch = async () => new Response(JSON.stringify({ error: "UNAUTHORIZED" }), {
      status: 401,
      headers: { "content-type": "application/json" }
    });
    const app401 = createLiveApp();
    await app401.bootstrap();
    assert.ok(elements.get("app-view").innerHTML.includes("Continue with GitHub"));

    // 2) /api/me returns 200 -> renders dashboard
    fakeWin.location.hash = "#/dashboard";
    globalThis.fetch = async (url) => {
      if (url === "/api/me") {
        return new Response(JSON.stringify({
          id: "m1",
          displayName: "Smoke PM",
          githubLogin: "smoke-pm",
          workspaces: [{ workspaceId: "ws1", workspaceName: "Smoke WS", role: "PM" }]
        }), { status: 200, headers: { "content-type": "application/json" } });
      }
      if (url.includes("/repos/summary")) {
        return new Response("[]", { status: 200, headers: { "content-type": "application/json" } });
      }
      if (url.includes("/repos")) {
        return new Response("[]", { status: 200, headers: { "content-type": "application/json" } });
      }
      if (url.includes("/summary")) {
        return new Response(JSON.stringify({
          mergedInRange: 2,
          openPrs: 1,
          waitingForReview: 0,
          medianReviewTurnaroundHours: 1.5
        }), { status: 200, headers: { "content-type": "application/json" } });
      }
      if (url.includes("/flags") || url.includes("/activity")) {
        return new Response(JSON.stringify({ items: [], nextCursor: null }), {
          status: 200,
          headers: { "content-type": "application/json" }
        });
      }
      if (url.includes("/standup")) {
        return new Response(JSON.stringify({ repos: [] }), {
          status: 200,
          headers: { "content-type": "application/json" }
        });
      }
      return new Response("{}", { status: 200, headers: { "content-type": "application/json" } });
    };

    const app200 = createLiveApp();
    await app200.bootstrap();
    const html200 = elements.get("app-view").innerHTML;
    assert.ok(html200.includes("Needs Attention"), `Unexpected dashboard HTML: ${html200}`);
  } finally {
    globalThis.document = origDoc;
    globalThis.window = origWin;
    globalThis.sessionStorage = origSession;
    globalThis.fetch = origFetch;
  }
});

test("smoke test: demo mode renders every route without throwing", async () => {
  const { elements, fakeDoc, fakeWin, fakeStorage, winListeners } = createFakeDom("?demo=1", "#/dashboard");
  const origDoc = globalThis.document;
  const origWin = globalThis.window;
  const origSession = globalThis.sessionStorage;

  globalThis.document = fakeDoc;
  globalThis.window = fakeWin;
  globalThis.sessionStorage = fakeStorage;

  try {
    await import(`../app.js?smoke=${Date.now()}`);
    for (const fn of winListeners.get("DOMContentLoaded") || []) {
      fn({ type: "DOMContentLoaded" });
    }

    const routes = [
      "#/login", "#/onboarding", "#/dashboard", "#/team",
      "#/developer", "#/prs", "#/tasks", "#/calendar", "#/reports", "#/settings"
    ];
    for (const route of routes) {
      fakeWin.location.hash = route;
      for (const fn of winListeners.get("hashchange") || []) {
        fn({ type: "hashchange" });
      }
      assert.ok(elements.get("app-view").innerHTML.length > 0, `Empty render for demo route ${route}`);
    }
  } finally {
    globalThis.document = origDoc;
    globalThis.window = origWin;
    globalThis.sessionStorage = origSession;
  }
});
