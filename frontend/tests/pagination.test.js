import test from "node:test";
import assert from "node:assert/strict";
import { buildQuery, mergeCursorPage } from "../pagination.js";

test("mergeCursorPage appends items and tracks nextCursor", () => {
  const page1 = mergeCursorPage([], { items: [{ id: "1" }, { id: "2" }], nextCursor: "cur-2" });
  assert.equal(page1.items.length, 2);
  assert.equal(page1.nextCursor, "cur-2");
  assert.equal(page1.hasMore, true);

  const page2 = mergeCursorPage(page1.items, { items: [{ id: "3" }], nextCursor: null });
  assert.deepEqual(page2.items.map((x) => x.id), ["1", "2", "3"]);
  assert.equal(page2.nextCursor, null);
  assert.equal(page2.hasMore, false);
});

test("buildQuery skips empty and all values", () => {
  assert.equal(buildQuery({ repo: "all", state: "open", q: "" }), "?state=open");
  assert.equal(buildQuery({ repo: "all", q: null }), "");
});
