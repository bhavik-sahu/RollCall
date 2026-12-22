import test from "node:test";
import assert from "node:assert/strict";
import { createDemoFetch } from "../demo-data.js";

test("scope ?repo= filters repos/summary, team counts/repos, and developer profile PRs/timeline/reviews", async () => {
  const { fetch: demoFetch } = createDemoFetch();
  const wsId = "11111111-1111-4111-8111-111111111111";
  const repoApiId = "aaaa1111-1111-4111-8111-111111111111";

  const reposSummaryRes = await demoFetch(`/api/workspaces/${wsId}/repos/summary?repo=${repoApiId}`);
  const reposSummary = await reposSummaryRes.json();
  assert.equal(reposSummary.length, 1);
  assert.equal(reposSummary[0].id, repoApiId);

  const teamRes = await demoFetch(`/api/workspaces/${wsId}/team?repo=${repoApiId}`);
  const team = await teamRes.json();
  assert.ok(team.length > 0);
  for (const member of team) {
    assert.ok(member.repos.every((r) => r.id === repoApiId));
  }

  const profileRes = await demoFetch(`/api/workspaces/${wsId}/developers/101/profile?repo=${repoApiId}`);
  const profile = await profileRes.json();
  assert.ok(profile.header.repos.every((r) => r.id === repoApiId));
  assert.ok(profile.timeline.items.every((item) => item.repo.id === repoApiId));
  assert.ok(profile.pullRequests.items.every((pr) => pr.repo.id === repoApiId));
  assert.ok(profile.reviews.items.every((rev) => rev.repo.id === repoApiId));
});
