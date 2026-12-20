/**
 * Cursor pagination and query-string helpers.
 */

export function mergeCursorPage(existingItems = [], pageResponse = {}) {
  const incoming = Array.isArray(pageResponse?.items) ? pageResponse.items : [];
  const nextCursor = pageResponse?.nextCursor || null;
  return {
    items: [...existingItems, ...incoming],
    nextCursor,
    hasMore: Boolean(nextCursor)
  };
}

export function buildQuery(params = {}) {
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value === null || value === undefined || value === "" || value === "all") {
      continue;
    }
    search.set(key, String(value));
  }
  const qs = search.toString();
  return qs ? `?${qs}` : "";
}
