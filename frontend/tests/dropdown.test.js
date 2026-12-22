import test from "node:test";
import assert from "node:assert/strict";
import { buildRcDropdownHtml } from "../dropdown.js";

test("buildRcDropdownHtml emits animated SVG speech-bubble structure and escapes hostile XSS strings", () => {
  const hostileLabel = `<img src=x onerror=alert(1)>"><script>alert(1)</script>' \``;
  const html = buildRcDropdownHtml({
    id: "global-scope-select",
    selected: "repo-1",
    monoTrigger: true,
    title: `Scope "test" <script>`,
    items: [
      { value: "all", label: "All repos (2)" },
      { value: "repo-1", label: hostileLabel }
    ]
  });

  assert.ok(html.includes('class="rc-dropdown"'));
  assert.ok(html.includes('class="rc-dropdown-trigger mono-trigger"'));
  assert.ok(html.includes('class="rc-dropdown-menu"'));
  assert.ok(html.includes('class="rc-dropdown-shadow-svg"'));
  assert.ok(html.includes('class="rc-dropdown-svg"'));
  assert.ok(html.includes('class="rc-border1"'));
  assert.ok(html.includes('class="rc-border2"'));
  assert.ok(html.includes('aria-expanded="false"'));
  assert.ok(html.includes('aria-selected="true"'));
  assert.equal(html.includes("<img"), false);
  assert.equal(html.includes("<script"), false);
  assert.ok(html.includes("&lt;img src=x onerror=alert(1)&gt;"));
  assert.ok(html.includes("&quot;&gt;&lt;script&gt;alert(1)&lt;/script&gt;"));
});
