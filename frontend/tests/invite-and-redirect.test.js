import test from "node:test";
import assert from "node:assert/strict";
import { createInviteStorage, isValidGitHubInstallUrl } from "../live.js";

function createMemoryStorage() {
  const map = new Map();
  return {
    getItem: (k) => (map.has(k) ? map.get(k) : null),
    setItem: (k, v) => map.set(k, String(v)),
    removeItem: (k) => map.delete(k)
  };
}

test("invite storage saves token, returns it after login, expires at 30m, and clears on outcome", () => {
  let now = 1_000_000;
  const storage = createMemoryStorage();
  const inviteStorage = createInviteStorage(storage, () => now);

  inviteStorage.save("tok-secret-1");
  assert.equal(inviteStorage.getValid(), "tok-secret-1");

  // Still valid at 29 minutes
  now += 29 * 60 * 1000;
  assert.equal(inviteStorage.getValid(), "tok-secret-1");

  // Expired after 30 minutes
  now += 2 * 60 * 1000;
  assert.equal(inviteStorage.getValid(), null);

  // Saved again and cleared on success/failure/logout
  inviteStorage.save("tok-secret-2");
  assert.equal(inviteStorage.getValid(), "tok-secret-2");
  inviteStorage.clear();
  assert.equal(inviteStorage.getValid(), null);
});

test("isValidGitHubInstallUrl accepts only https://github.com/apps/ URLs", () => {
  assert.equal(isValidGitHubInstallUrl("https://github.com/apps/rollcall-dev/installations/new?state=abc"), true);
  assert.equal(isValidGitHubInstallUrl("http://github.com/apps/rollcall-dev/installations/new"), false);
  assert.equal(isValidGitHubInstallUrl("https://evil.com/apps/rollcall-dev/installations/new"), false);
  assert.equal(isValidGitHubInstallUrl("https://github.com/login/oauth/authorize"), false);
  assert.equal(isValidGitHubInstallUrl("javascript:alert(1)"), false);
  assert.equal(isValidGitHubInstallUrl(null), false);
});

