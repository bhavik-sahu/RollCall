/**
 * Same-origin API client with CSRF header, 30s per-attempt timeout,
 * cold-start retry/backoff (~90s budget), and centralized error mapping.
 */

export class ApiError extends Error {
  constructor(status, message, { retryable = false, code = null } = {}) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.retryable = retryable;
    this.code = code;
  }
}

export function readCookie(name, cookieHeader = typeof document !== "undefined" ? document.cookie : "") {
  if (!cookieHeader) {
    return null;
  }
  const prefix = `${name}=`;
  const parts = cookieHeader.split(";");
  for (const part of parts) {
    const trimmed = part.trim();
    if (trimmed.startsWith(prefix)) {
      return decodeURIComponent(trimmed.slice(prefix.length));
    }
  }
  return null;
}

export function createApiClient(options = {}) {
  const fetchFn = options.fetchFn || ((url, init) => fetch(url, init));
  const sleepFn = options.sleepFn || ((ms) => new Promise((resolve) => setTimeout(resolve, ms)));
  const nowFn = options.nowFn || (() => Date.now());
  const getXsrfToken = options.getXsrfToken || (() => readCookie("XSRF-TOKEN"));
  const timeoutMs = options.timeoutMs ?? 30_000;
  const maxRetryTotalMs = options.maxRetryTotalMs ?? 90_000;
  const baseBackoffMs = options.baseBackoffMs ?? 2_000;
  let onUnauthorized = options.onUnauthorized || (() => {});
  let onWakingUp = options.onWakingUp || (() => {});

  function setHandlers({ onUnauthorized: unauthHandler, onWakingUp: wakingHandler } = {}) {
    if (unauthHandler) onUnauthorized = unauthHandler;
    if (wakingHandler) onWakingUp = wakingHandler;
  }

  async function request(path, { method = "GET", body, headers = {}, signal } = {}) {
    const upperMethod = method.toUpperCase();
    const isSafeMethod = upperMethod === "GET" || upperMethod === "HEAD" || upperMethod === "OPTIONS";
    const startMs = nowFn();
    let attempt = 0;
    let wakingBannerShown = false;

    try {
      while (true) {
        const reqHeaders = new Headers(headers);
        reqHeaders.set("Accept", "application/json");
        if (body !== undefined && body !== null && !reqHeaders.has("Content-Type")) {
          reqHeaders.set("Content-Type", "application/json");
        }
        if (!isSafeMethod) {
          const xsrf = getXsrfToken();
          if (xsrf) {
            reqHeaders.set("X-XSRF-TOKEN", xsrf);
          }
        }

        const controller = new AbortController();
        const timeoutId = setTimeout(() => controller.abort(), timeoutMs);
        if (signal) {
          if (signal.aborted) {
            clearTimeout(timeoutId);
            throw new DOMException("Aborted", "AbortError");
          }
          signal.addEventListener("abort", () => controller.abort(), { once: true });
        }

        let response;
        try {
          response = await fetchFn(path, {
            method: upperMethod,
            credentials: "same-origin",
            headers: reqHeaders,
            body: body !== undefined && body !== null ? JSON.stringify(body) : undefined,
            signal: controller.signal
          });
        } catch (err) {
          clearTimeout(timeoutId);
          if (signal?.aborted) {
            throw err;
          }
          const elapsed = nowFn() - startMs;
          const delay = Math.min(baseBackoffMs * Math.pow(2, attempt), 20_000);
          if (elapsed + delay <= maxRetryTotalMs) {
            if (!wakingBannerShown) {
              wakingBannerShown = true;
              onWakingUp(true);
            }
            attempt += 1;
            await sleepFn(delay);
            continue;
          }
          throw new ApiError(0, "Unable to reach the server. Please retry.", { retryable: true });
        } finally {
          clearTimeout(timeoutId);
        }

        if (response.status === 502 || response.status === 504) {
          const elapsed = nowFn() - startMs;
          const delay = Math.min(baseBackoffMs * Math.pow(2, attempt), 20_000);
          if (elapsed + delay <= maxRetryTotalMs) {
            if (!wakingBannerShown) {
              wakingBannerShown = true;
              onWakingUp(true);
            }
            attempt += 1;
            await sleepFn(delay);
            continue;
          }
          throw new ApiError(response.status, "Server is waking up or unavailable. Please retry.", {
            retryable: true
          });
        }

        if (response.ok) {
          if (response.status === 204) {
            return null;
          }
          const contentType = response.headers?.get?.("content-type") || "";
          if (contentType.includes("application/json")) {
            return await response.json();
          }
          const text = await response.text();
          if (!text) {
            return null;
          }
          try {
            return JSON.parse(text);
          } catch {
            return text;
          }
        }

        let payload = null;
        try {
          payload = await response.json();
        } catch {
          payload = null;
        }
        const serverMsg = payload?.message || null;
        const serverCode = payload?.error || null;

        if (response.status === 503 && serverCode !== "RATE_LIMITED") {
          const elapsed = nowFn() - startMs;
          const delay = Math.min(baseBackoffMs * Math.pow(2, attempt), 20_000);
          if (elapsed + delay <= maxRetryTotalMs) {
            if (!wakingBannerShown) {
              wakingBannerShown = true;
              onWakingUp(true);
            }
            attempt += 1;
            await sleepFn(delay);
            continue;
          }
          throw new ApiError(503, "Server is waking up or unavailable. Please retry.", {
            retryable: true,
            code: serverCode
          });
        }

        if (response.status === 401) {
          onUnauthorized();
          throw new ApiError(401, "Authentication required", { code: serverCode });
        }
        if (response.status === 403) {
          throw new ApiError(403, "You do not have access", { code: serverCode });
        }
        if (response.status === 404) {
          throw new ApiError(404, serverMsg || "Not found", { code: serverCode });
        }
        if (response.status === 400 || response.status === 409) {
          throw new ApiError(response.status, serverMsg || "Request failed", { code: serverCode });
        }
        if (response.status === 503) {
          throw new ApiError(503, "GitHub rate limit, try again soon", { code: serverCode });
        }

        throw new ApiError(response.status, serverMsg || "Unexpected server error", {
          retryable: response.status >= 500,
          code: serverCode
        });
      }
    } finally {
      if (wakingBannerShown) {
        onWakingUp(false);
      }
    }
  }

  return {
    request,
    setHandlers,
    get: (path, opts) => request(path, { ...opts, method: "GET" }),
    post: (path, body, opts) => request(path, { ...opts, method: "POST", body }),
    put: (path, body, opts) => request(path, { ...opts, method: "PUT", body }),
    patch: (path, body, opts) => request(path, { ...opts, method: "PATCH", body }),
    del: (path, body, opts) => request(path, { ...opts, method: "DELETE", body })
  };
}
