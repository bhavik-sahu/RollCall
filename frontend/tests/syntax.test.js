import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";
import { execFileSync } from "node:child_process";

const FRONTEND_DIR = path.resolve(import.meta.dirname, "..");

test("all non-test .js files in frontend/ pass node --check", () => {
  const entries = fs.readdirSync(FRONTEND_DIR, { withFileTypes: true });
  const jsFiles = entries
    .filter((e) => e.isFile() && e.name.endsWith(".js"))
    .map((e) => e.name);

  assert.ok(jsFiles.length > 0, "Expected non-test .js files in frontend/");

  for (const file of jsFiles) {
    const fullPath = path.join(FRONTEND_DIR, file);
    try {
      execFileSync(process.execPath, ["--check", fullPath], { stdio: "pipe" });
    } catch (err) {
      const stderr = err.stderr ? err.stderr.toString("utf8") : err.message;
      assert.fail(`Syntax error in ${file}:\n${stderr}`);
    }
  }
});

test("every script referenced in index.html exists on disk", () => {
  const html = fs.readFileSync(path.join(FRONTEND_DIR, "index.html"), "utf8");
  const scriptSrcs = [...html.matchAll(/<script[^>]*\ssrc=["']([^"']+)["']/gi)].map((m) => m[1]);
  assert.ok(scriptSrcs.length > 0, "Expected at least one <script src=...> in index.html");
  for (const src of scriptSrcs) {
    const target = path.join(FRONTEND_DIR, src);
    assert.equal(fs.existsSync(target), true, `Missing script referenced in index.html: ${src}`);
  }
});
