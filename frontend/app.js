import { createLiveApp } from "./live.js";

/**
 * RollCall unified application entry point (real mode & ?demo=1 mode share one UI).
 */

function initThemeAndMobileSidebar() {
  const themeBtn = document.getElementById("theme-toggle");
  if (themeBtn) {
    themeBtn.addEventListener("click", () => {
      const root = document.documentElement;
      const next = root.getAttribute("data-theme") === "light" ? "dark" : "light";
      root.setAttribute("data-theme", next);
    });
  }

  const sidebar = document.getElementById("sidebar");
  const openBtn = document.getElementById("mobile-sidebar-open");
  const closeBtn = document.getElementById("mobile-sidebar-close");
  openBtn?.addEventListener("click", () => sidebar?.classList.add("open"));
  closeBtn?.addEventListener("click", () => sidebar?.classList.remove("open"));
}

function initSearchShortcut() {
  window.addEventListener("keydown", (e) => {
    if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "k") {
      e.preventDefault();
      const input = document.getElementById("global-search-input");
      if (input) {
        input.focus();
        input.select();
      }
    }
  });
}

window.addEventListener("DOMContentLoaded", () => {
  const isDemo = new URLSearchParams(window.location.search).get("demo") === "1";
  initThemeAndMobileSidebar();
  initSearchShortcut();
  const app = createLiveApp({ demoMode: isDemo });
  app.bootstrap();
});
