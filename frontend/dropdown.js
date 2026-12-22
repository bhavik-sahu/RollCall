import { escapeHtml } from "./sanitize.js";

/**
 * Animated SVG speech-bubble dropdown component (CSP-safe, zero inline handlers).
 */

export function buildRcDropdownHtml({
  id,
  selected,
  items = [],
  extraCls = "",
  alignRight = false,
  monoTrigger = false,
  title = ""
}) {
  const selectedItem = items.find((i) => i.value === selected) || items[0] || { value: "", label: "" };
  const menuCls = alignRight ? "rc-dropdown-menu align-right" : "rc-dropdown-menu";

  const rowsHtml = items.map((item) => `
    <div class="rc-dropdown-item ${item.value === selectedItem.value ? "selected" : ""}"
         role="option"
         aria-selected="${item.value === selectedItem.value ? "true" : "false"}"
         data-value="${escapeHtml(item.value)}">
      <span class="rc-dropdown-item-label">${escapeHtml(item.label)}</span>
      <svg class="rc-check" viewBox="0 0 24 24" aria-hidden="true"><polyline points="20 6 9 17 4 12"/></svg>
    </div>
  `).join("");

  const rootCls = extraCls ? `rc-dropdown ${escapeHtml(extraCls)}` : "rc-dropdown";

  return `
    <div class="${rootCls}" id="${escapeHtml(id)}" data-selected="${escapeHtml(selectedItem.value)}"${title ? ` title="${escapeHtml(title)}"` : ""}>
      <button class="rc-dropdown-trigger${monoTrigger ? " mono-trigger" : ""}"
              type="button" aria-haspopup="listbox" aria-expanded="false">
        <span class="rc-dropdown-label">${escapeHtml(selectedItem.label)}</span>
        <svg class="rc-dropdown-chevron" viewBox="0 0 24 24" aria-hidden="true">
          <polyline points="6 9 12 15 18 9"/>
        </svg>
      </button>

      <div class="${menuCls}" role="listbox">
        <svg class="rc-dropdown-shadow-svg" width="0" height="0" viewBox="0 0 0 0" aria-hidden="true">
          <path class="rc-shadow-path" style="fill:#000000; opacity:0.55; filter:blur(10px)" d=""/>
        </svg>

        <svg class="rc-dropdown-svg" aria-hidden="true" xmlns="http://www.w3.org/2000/svg">
          <path class="rc-border1" id="${escapeHtml(id)}-b1" d=""/>
          <path class="rc-border2" id="${escapeHtml(id)}-b2" d=""/>
        </svg>

        <div class="rc-dropdown-items" id="${escapeHtml(id)}-items">
          ${rowsHtml}
        </div>
      </div>
    </div>
  `;
}

export function rcUpdateSvgFrame(id) {
  const el = document.getElementById(id);
  if (!el) return;
  const menu = el.querySelector(".rc-dropdown-menu");
  const items = el.querySelector(".rc-dropdown-items");
  const svgEl = el.querySelector(".rc-dropdown-svg");
  const shadowSvg = el.querySelector(".rc-dropdown-shadow-svg");
  const shadowPath = el.querySelector(".rc-shadow-path");
  if (!menu || !items || !svgEl) return;

  const W = Math.max(items.offsetWidth || menu.offsetWidth || 190, 120);
  const H = Math.max(items.offsetHeight || 40, 36);
  const N = 7;
  const totalH = H + N;
  const r = 8;
  const alignRight = menu.classList.contains("align-right");
  const caretX = alignRight ? Math.max(W / 2, W - 28) : Math.min(W / 2, 28);
  const midX = W / 2;

  svgEl.setAttribute("viewBox", `0 0 ${W} ${totalH}`);
  svgEl.setAttribute("width", String(W));
  svgEl.setAttribute("height", String(totalH));

  if (shadowSvg && shadowPath) {
    shadowSvg.setAttribute("viewBox", `0 0 ${W} ${totalH}`);
    shadowSvg.setAttribute("width", String(W));
    shadowSvg.setAttribute("height", String(totalH));
    const fullPath = `M ${caretX},0 L ${caretX + N},${N} L ${W - r},${N} Q ${W},${N} ${W},${N + r} L ${W},${totalH - r} Q ${W},${totalH} ${W - r},${totalH} L ${r},${totalH} Q 0,${totalH} 0,${totalH - r} L 0,${N + r} Q 0,${N} ${r},${N} L ${caretX - N},${N} Z`;
    shadowPath.setAttribute("d", fullPath);
  }

  const b1 = el.querySelector(`#${id}-b1`);
  const b2 = el.querySelector(`#${id}-b2`);
  if (!b1 || !b2) return;

  const path1 = `M ${midX},${totalH} L ${r},${totalH} Q 0,${totalH} 0,${totalH - r} L 0,${N + r} Q 0,${N} ${r},${N} L ${caretX - N},${N} L ${caretX},0`;
  const path2 = `M ${caretX},0 L ${caretX + N},${N} L ${W - r},${N} Q ${W},${N} ${W},${N + r} L ${W},${totalH - r} Q ${W},${totalH} ${W - r},${totalH} L ${midX},${totalH}`;

  b1.setAttribute("d", path1);
  b2.setAttribute("d", path2);

  const p1 = Math.ceil(b1.getTotalLength ? b1.getTotalLength() : W + H + N);
  const p2 = Math.ceil(b2.getTotalLength ? b2.getTotalLength() : W + H + N);
  menu.style?.setProperty("--rc-p1", String(p1));
  menu.style?.setProperty("--rc-p2", String(p2));
}

export function rcOpenDropdown(id) {
  const el = document.getElementById(id);
  if (!el) return;
  rcUpdateSvgFrame(id);
  void el.offsetWidth;
  el.classList.add("expanded");
  const trigger = el.querySelector(".rc-dropdown-trigger");
  if (trigger) trigger.setAttribute("aria-expanded", "true");
}

export function rcCloseDropdown(id) {
  const el = document.getElementById(id);
  if (!el) return;
  el.classList.remove("expanded");
  const trigger = el.querySelector(".rc-dropdown-trigger");
  if (trigger) trigger.setAttribute("aria-expanded", "false");
}

export function rcToggleDropdown(id) {
  const el = document.getElementById(id);
  if (!el) return;
  const isExpanded = el.classList.contains("expanded");
  document.querySelectorAll(".rc-dropdown.expanded").forEach((d) => {
    if (d.id !== id) rcCloseDropdown(d.id);
  });
  if (isExpanded) rcCloseDropdown(id);
  else rcOpenDropdown(id);
}

export function rcSetDropdownValue(id, value) {
  const el = document.getElementById(id);
  if (!el) return;
  el.setAttribute("data-selected", value);
  let matchedLabel = "";
  el.querySelectorAll(".rc-dropdown-item").forEach((item) => {
    const isSelected = item.getAttribute("data-value") === value;
    item.classList.toggle("selected", isSelected);
    item.setAttribute("aria-selected", isSelected ? "true" : "false");
    if (isSelected) {
      const lbl = item.querySelector(".rc-dropdown-item-label");
      matchedLabel = lbl ? lbl.textContent.trim() : item.textContent.trim();
    }
  });
  const label = el.querySelector(".rc-dropdown-label");
  if (label && matchedLabel) {
    label.textContent = matchedLabel;
  }
}

let globalDropdownListenersBound = false;

export function bindRcDropdown(id, changeHandler) {
  const el = document.getElementById(id);
  if (!el) return;

  el.querySelector(".rc-dropdown-trigger")?.addEventListener("click", () => rcToggleDropdown(id));
  el.querySelectorAll(".rc-dropdown-item").forEach((itemEl) => {
    itemEl.addEventListener("click", () => {
      const value = itemEl.getAttribute("data-value");
      rcSetDropdownValue(id, value);
      rcCloseDropdown(id);
      if (typeof changeHandler === "function") {
        changeHandler(value);
      }
    });
  });

  if (!globalDropdownListenersBound && typeof document !== "undefined") {
    globalDropdownListenersBound = true;
    document.addEventListener("click", (e) => {
      if (!e.target.closest(".rc-dropdown")) {
        document.querySelectorAll(".rc-dropdown.expanded").forEach((d) => rcCloseDropdown(d.id));
      }
    });
    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape") {
        document.querySelectorAll(".rc-dropdown.expanded").forEach((d) => rcCloseDropdown(d.id));
      }
    });
  }
}

