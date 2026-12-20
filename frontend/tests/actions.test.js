import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import path from "node:path";

const FRONTEND_DIR = path.resolve(import.meta.dirname, "..");

test("every data-rc-action in app.js has a matching case in initDemoDelegation and vice versa", () => {
  const src = fs.readFileSync(path.join(FRONTEND_DIR, "app.js"), "utf8");
  const delegStart = src.indexOf("function initDemoDelegation()");
  assert.ok(delegStart !== -1, "initDemoDelegation() not found in app.js");

  const delegBlock = src.slice(delegStart);
  const attrActions = new Set([...src.matchAll(/data-rc-action="([^"]+)"/g)].map((m) => m[1]));
  const caseActions = new Set([...delegBlock.matchAll(/case "([^"]+)":/g)].map((m) => m[1]));

  const missingInDelegation = [...attrActions].filter((a) => !caseActions.has(a));
  const extraInDelegation = [...caseActions].filter((a) => !attrActions.has(a));

  assert.deepEqual(missingInDelegation, [], `Actions missing from initDemoDelegation: ${missingInDelegation.join(", ")}`);
  assert.deepEqual(extraInDelegation, [], `Unused cases in initDemoDelegation: ${extraInDelegation.join(", ")}`);
});
