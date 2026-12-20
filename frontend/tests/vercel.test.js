import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";

test("vercel.json enforces strict CSP and proxies required backend paths", () => {
  const vercelPath = path.resolve(import.meta.dirname, "..", "vercel.json");
  const config = JSON.parse(fs.readFileSync(vercelPath, "utf8"));

  const sources = (config.rewrites || []).map((r) => r.source);
  assert.ok(sources.some((s) => s.startsWith("/api")));
  assert.ok(sources.some((s) => s.startsWith("/oauth2")));
  assert.ok(sources.some((s) => s.startsWith("/login/oauth2")));

  const rootHeaders = (config.headers || []).find((h) => h.source === "/(.*)")?.headers || [];
  const csp = rootHeaders.find((h) => h.key === "Content-Security-Policy")?.value || "";
  assert.ok(csp.includes("default-src 'self'"));
  assert.ok(csp.includes("script-src 'self'"));
  assert.ok(csp.includes("object-src 'none'"));
  assert.ok(csp.includes("frame-ancestors 'none'"));
  assert.ok(csp.includes("base-uri 'self'"));
  assert.ok(csp.includes("form-action 'self'"));

  const scriptSrcDirective = csp.split(";").find((d) => d.trim().startsWith("script-src")) || "";
  assert.equal(scriptSrcDirective.includes("'unsafe-inline'"), false);
  assert.equal(scriptSrcDirective.includes("'unsafe-eval'"), false);
});

