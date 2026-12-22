import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";

const FRONTEND_DIR = path.resolve(import.meta.dirname, "..");

test("no inline on* event attributes exist in index.html or production JS files", () => {
  const files = ["index.html", "app.js", "live.js", "templates.js", "icons.js", "adapters.js", "dropdown.js"];
  const inlinePattern = /\bon(click|change|input|submit|keydown|keyup|focus|blur|mouseenter|mouseleave)\s*=/i;
  for (const file of files) {
    const src = fs.readFileSync(path.join(FRONTEND_DIR, file), "utf8");
    assert.equal(inlinePattern.test(src), false, `Inline event handler found in ${file}`);
  }
});
