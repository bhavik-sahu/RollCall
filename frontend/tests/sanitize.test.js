import test from "node:test";
import assert from "node:assert/strict";
import { escapeHtml, safeAvatarUrl } from "../sanitize.js";

test("escapeHtml neutralizes hostile XSS strings", () => {
  const imgPayload = "<img src=x onerror=alert(1)>";
  const escapedImg = escapeHtml(imgPayload);
  assert.equal(escapedImg, "&lt;img src=x onerror=alert(1)&gt;");
  assert.equal(escapedImg.includes("<"), false);

  const scriptPayload = "\"><script>alert('xss')</script>";
  const escapedScript = escapeHtml(scriptPayload);
  assert.equal(escapedScript, "&quot;&gt;&lt;script&gt;alert(&#39;xss&#39;)&lt;/script&gt;");
  assert.equal(escapedScript.includes("<script>"), false);

  assert.equal(escapeHtml(null), "");
  assert.equal(escapeHtml(undefined), "");
});

test("safeAvatarUrl allows only https avatars.githubusercontent.com", () => {
  assert.equal(
    safeAvatarUrl("https://avatars.githubusercontent.com/u/12345?v=4"),
    "https://avatars.githubusercontent.com/u/12345?v=4"
  );
  assert.equal(safeAvatarUrl("http://avatars.githubusercontent.com/u/1"), null);
  assert.equal(safeAvatarUrl("https://evil.example.com/avatar.png"), null);
  assert.equal(safeAvatarUrl("javascript:alert(1)"), null);
});
