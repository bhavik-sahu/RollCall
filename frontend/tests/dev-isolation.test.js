import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";

const FRONTEND_DIR = path.resolve(import.meta.dirname, "..");

test("vercel.json, index.html, and production JS files do not reference frontend/dev", () => {
  const filesToCheck = [
    "vercel.json", "index.html", "api.js", "app.js", "live.js",
    "templates.js", "adapters.js", "icons.js", "dropdown.js", "demo-data.js", "sanitize.js", "pagination.js"
  ];
  for (const file of filesToCheck) {
    const content = fs.readFileSync(path.join(FRONTEND_DIR, file), "utf8");
    assert.equal(content.includes("dev/mock-api"), false, `${file} must not reference dev/mock-api`);
    assert.equal(content.includes("frontend/dev"), false, `${file} must not reference frontend/dev`);
  }

  const vercelIgnore = fs.readFileSync(path.join(FRONTEND_DIR, ".vercelignore"), "utf8");
  assert.ok(vercelIgnore.includes("dev/"));
  assert.ok(vercelIgnore.includes("tests/"));
  assert.ok(vercelIgnore.includes("package.json"));
});
