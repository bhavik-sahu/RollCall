import test from "node:test";
import assert from "node:assert/strict";
import { ApiError, createApiClient, readCookie } from "../api.js";

test("readCookie extracts XSRF-TOKEN", () => {
  assert.equal(readCookie("XSRF-TOKEN", "SESSION=abc; XSRF-TOKEN=tok-123"), "tok-123");
  assert.equal(readCookie("XSRF-TOKEN", "SESSION=abc"), null);
});

test("api client sends X-XSRF-TOKEN on POST and omits it on GET", async () => {
  const calls = [];
  const client = createApiClient({
    getXsrfToken: () => "xsrf-secret-val",
    fetchFn: async (url, init) => {
      calls.push({ url, method: init.method, headers: init.headers, credentials: init.credentials });
      return new Response(JSON.stringify({ ok: true }), {
        status: 200,
        headers: { "content-type": "application/json" }
      });
    }
  });

  await client.get("/api/me");
  await client.post("/api/workspaces", { name: "Acme" });

  assert.equal(calls[0].credentials, "same-origin");
  assert.equal(calls[0].headers.get("X-XSRF-TOKEN"), null);
  assert.equal(calls[1].headers.get("X-XSRF-TOKEN"), "xsrf-secret-val");
});

test("api client invokes onUnauthorized on 401 and does not retry 4xx", async () => {
  let unauthCalls = 0;
  let fetchCount = 0;
  const client = createApiClient({
    onUnauthorized: () => { unauthCalls += 1; },
    fetchFn: async () => {
      fetchCount += 1;
      return new Response(JSON.stringify({ error: "UNAUTHORIZED", message: "Auth required" }), {
        status: 401,
        headers: { "content-type": "application/json" }
      });
    }
  });

  await assert.rejects(() => client.get("/api/me"), (err) => {
    assert.ok(err instanceof ApiError);
    assert.equal(err.status, 401);
    return true;
  });
  assert.equal(unauthCalls, 1);
  assert.equal(fetchCount, 1);
});

test("api client maps 403 and 503 without retrying", async () => {
  let fetchCount = 0;
  const client403 = createApiClient({
    fetchFn: async () => {
      fetchCount += 1;
      return new Response("{}", { status: 403, headers: { "content-type": "application/json" } });
    }
  });
  await assert.rejects(() => client403.get("/api/workspaces/1/settings"), { message: "You do not have access" });
  assert.equal(fetchCount, 1);

  const client503RateLimited = createApiClient({
    fetchFn: async () => new Response(JSON.stringify({ error: "RATE_LIMITED", message: "Rate limited" }), {
      status: 503,
      headers: { "content-type": "application/json" }
    })
  });
  await assert.rejects(() => client503RateLimited.post("/api/workspaces/1/github/backfill", {}), {
    message: "GitHub rate limit, try again soon"
  });
});

test("api client retries transient 503 without RATE_LIMITED and shows waking banner", async () => {
  let now = 0;
  const wakingStates = [];
  let attempts = 0;

  const client = createApiClient({
    nowFn: () => now,
    sleepFn: async (ms) => { now += ms; },
    onWakingUp: (val) => wakingStates.push(val),
    baseBackoffMs: 1000,
    maxRetryTotalMs: 5000,
    fetchFn: async () => {
      attempts += 1;
      if (attempts < 3) {
        return new Response("Service Unavailable", { status: 503 });
      }
      return new Response(JSON.stringify({ status: "ok" }), {
        status: 200,
        headers: { "content-type": "application/json" }
      });
    }
  });

  const res = await client.get("/api/me");
  assert.deepEqual(res, { status: "ok" });
  assert.equal(attempts, 3);
  assert.deepEqual(wakingStates, [true, false]);
});

test("api client retries with backoff on network error and toggles waking banner", async () => {
  let now = 0;
  const sleeps = [];
  const wakingStates = [];
  let attempts = 0;

  const client = createApiClient({
    nowFn: () => now,
    sleepFn: async (ms) => {
      sleeps.push(ms);
      now += ms;
    },
    onWakingUp: (val) => wakingStates.push(val),
    baseBackoffMs: 1000,
    maxRetryTotalMs: 5000,
    fetchFn: async () => {
      attempts += 1;
      if (attempts < 3) {
        throw new TypeError("Failed to fetch");
      }
      return new Response(JSON.stringify({ status: "ok" }), {
        status: 200,
        headers: { "content-type": "application/json" }
      });
    }
  });

  const res = await client.get("/api/ping");
  assert.deepEqual(res, { status: "ok" });
  assert.equal(attempts, 3);
  assert.deepEqual(sleeps, [1000, 2000]);
  assert.deepEqual(wakingStates, [true, false]);
});
