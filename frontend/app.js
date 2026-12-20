import { createLiveApp } from "./live.js";

/**
 * ============================================================================
 * RollCall — Modern Minimalist Telemetry (v1.2.0 Multi-Repo Edition)
 * Inspired by clean SaaS mission controls (high clarity, soft elevation,
 * generous 18px radii, distinct semantic icon badges, and elegant typography)
 * All mock data is defined in the single MOCK_DATA object below.
 * ============================================================================
 */

/* ============================================================================
   1. MOCK DATA (Centralized & Easily Editable)
   ============================================================================ */
const MOCK_DATA = {
  workspace: {
    name: "Acme Engineering",
    team: "Platform & Product Core",
    timezone: "UTC",
    connectedAt: "2026-10-15"
  },

  // 2 Repositories
  repositories: [
    { 
      name: "acme/api-server", 
      defaultBranch: "main", 
      language: "Go / gRPC",
      description: "Core backend microservices and distributed data layer"
    },
    { 
      name: "acme/web-app", 
      defaultBranch: "main", 
      language: "TypeScript / React",
      description: "Customer dashboard, telemetry UI, and design system"
    }
  ],

  // 10 Engineers across 2 repositories
  // Membership is derived dynamically via getDevRepos(name) from activity!
  developers: [
    // Repo 1 Primary: acme/api-server
    {
      id: "dev-aarav",
      name: "Aarav Mehta",
      initials: "AM",
      role: "Staff Backend / Arch Lead",
      email: "aarav@acme.dev",
      github: "aaravm-acme",
      avatarColor: "#3B82F6",
      lastActivity: "18m ago (Pushed commit 4a9f1b in acme/api-server)",
      lastActivityTimestamp: Date.now() - 18 * 60 * 1000,
      activeToday: true,
      inactivityDays: 0,
      workload: "normal",
      workloadPct: 65,
      primaryRepo: "acme/api-server"
    },
    {
      id: "dev-sara",
      name: "Sara Khan",
      initials: "SK",
      role: "Distributed Systems Engineer",
      email: "sara@acme.dev",
      github: "sarak-acme",
      avatarColor: "#8B5CF6",
      lastActivity: "1h ago (Opened PR #147 in acme/api-server)",
      lastActivityTimestamp: Date.now() - 60 * 60 * 1000,
      activeToday: true,
      inactivityDays: 0,
      workload: "overloaded",
      workloadPct: 90,
      primaryRepo: "acme/api-server"
    },
    {
      id: "dev-rohan",
      name: "Rohan Das",
      initials: "RD",
      role: "Infrastructure & DevOps",
      email: "rohan@acme.dev",
      github: "rohand-acme",
      avatarColor: "#F59E0B",
      // PROBLEM 6: Developer with no GitHub activity for 3 days in Repo 1
      lastActivity: "3 days ago (Pushed to auth-jwt-v2 in acme/api-server)",
      lastActivityTimestamp: Date.now() - 3 * 24 * 60 * 60 * 1000,
      activeToday: false,
      inactivityDays: 3,
      workload: "low",
      workloadPct: 35,
      primaryRepo: "acme/api-server"
    },
    {
      id: "dev-arjun",
      name: "Arjun Patel",
      initials: "AP",
      role: "Database & Security Engineer",
      email: "arjun@acme.dev",
      github: "arjunp-acme",
      avatarColor: "#14B8A6",
      lastActivity: "2h ago (Build failed on PR #143 in acme/api-server)",
      lastActivityTimestamp: Date.now() - 2 * 60 * 60 * 1000,
      activeToday: true,
      inactivityDays: 0,
      workload: "normal",
      workloadPct: 60,
      primaryRepo: "acme/api-server"
    },
    {
      id: "dev-neha",
      name: "Neha Gupta",
      initials: "NG",
      role: "API Integration Engineer",
      email: "neha@acme.dev",
      github: "nehag-acme",
      avatarColor: "#06B6D4",
      lastActivity: "4h ago (Updated PR #140 in acme/api-server)",
      lastActivityTimestamp: Date.now() - 4 * 60 * 60 * 1000,
      activeToday: true,
      inactivityDays: 0,
      workload: "normal",
      workloadPct: 55,
      primaryRepo: "acme/api-server"
    },

    // Repo 2 Primary: acme/web-app
    {
      id: "dev-priya",
      name: "Priya Nair",
      initials: "PN",
      role: "Staff Frontend Engineer",
      email: "priya@acme.dev",
      github: "priyan-acme",
      avatarColor: "#10B981",
      lastActivity: "42m ago (Approved PR #150 in acme/web-app)",
      lastActivityTimestamp: Date.now() - 42 * 60 * 1000,
      activeToday: true,
      inactivityDays: 0,
      workload: "normal",
      workloadPct: 60,
      primaryRepo: "acme/web-app"
    },
    {
      id: "dev-vikram",
      name: "Vikram Rao",
      initials: "VR",
      role: "Senior UI Engineer",
      email: "vikram@acme.dev",
      github: "vikramr-acme",
      avatarColor: "#EC4899",
      lastActivity: "1h ago (Updated PR #149 in acme/web-app)",
      lastActivityTimestamp: Date.now() - 60 * 60 * 1000,
      activeToday: true,
      inactivityDays: 0,
      workload: "overloaded",
      workloadPct: 85,
      primaryRepo: "acme/web-app"
    },
    {
      id: "dev-elena",
      name: "Elena Rostova",
      initials: "ER",
      role: "Web Performance & Client Platform",
      email: "elena@acme.dev",
      github: "elenar-acme",
      avatarColor: "#6366F1",
      lastActivity: "3h ago (Pushed large PR #155 in acme/web-app)",
      lastActivityTimestamp: Date.now() - 3 * 60 * 60 * 1000,
      activeToday: true,
      inactivityDays: 0,
      workload: "overloaded",
      workloadPct: 80,
      primaryRepo: "acme/web-app"
    },
    {
      id: "dev-leo",
      name: "Leo Zhang",
      initials: "LZ",
      role: "Design Systems & Accessibility",
      email: "leo@acme.dev",
      github: "leoz-acme",
      avatarColor: "#84CC16",
      lastActivity: "4 days ago (Waiting review on PR #152 in acme/web-app)",
      lastActivityTimestamp: Date.now() - 4 * 24 * 60 * 60 * 1000,
      activeToday: false,
      inactivityDays: 4,
      workload: "low",
      workloadPct: 40,
      primaryRepo: "acme/web-app"
    },
    {
      id: "dev-maya",
      name: "Maya Lin",
      initials: "ML",
      role: "Full-Stack Client Analytics",
      email: "maya@acme.dev",
      github: "mayal-acme",
      avatarColor: "#F43F5E",
      lastActivity: "5h ago (Drafted PR #151 in acme/web-app)",
      lastActivityTimestamp: Date.now() - 5 * 60 * 60 * 1000,
      activeToday: true,
      inactivityDays: 0,
      workload: "normal",
      workloadPct: 50,
      primaryRepo: "acme/web-app"
    }
  ],

  // Pull Requests across both repos with deliberate problems & cross-repo reviews
  pullRequests: [
    // ----------------- acme/api-server PRs -----------------
    {
      id: 142,
      number: 142,
      title: "Refactor auth middleware to JWT v2 standard",
      repo: "acme/api-server",
      author: "Rohan Das",
      authorId: "dev-rohan",
      branch: "feat/jwt-v2-middleware",
      state: "In Review",
      additions: 380,
      deletions: 145,
      ciStatus: "passing",
      reviewStatus: "Waiting (4d)",
      ageDays: 4,
      openedDate: "4 days ago",
      ageFormatted: "4 days ago",
      linkedTask: "ACM-206",
      isProblem: true,
      problemType: "STALE_REVIEW", // PROBLEM 1: Stale PR in Repo 1
      problemDescription: "PR waiting 4 days for review in acme/api-server. Reviewer Aarav Mehta assigned.",
      description: "Replaces legacy cookie session token parser with modular JWT v2 verification pipeline including RS256 token caching in Redis.",
      reviewers: [{ name: "Aarav Mehta", status: "PENDING" }],
      commitsCount: 6,
      commentsCount: 3,
      historySummary: "Opened 4 days ago, awaiting reviewer response."
    },
    {
      id: 143,
      number: 143,
      title: "Integrate gRPC health check endpoints with Envoy proxy mesh",
      repo: "acme/api-server",
      author: "Arjun Patel",
      authorId: "dev-arjun",
      branch: "infra/grpc-health-envoy",
      state: "Open",
      additions: 290,
      deletions: 65,
      ciStatus: "failing", // PROBLEM 3: Failing CI PR in Repo 1
      reviewStatus: "Blocked by CI",
      ageDays: 1,
      openedDate: "Yesterday",
      ageFormatted: "Yesterday",
      linkedTask: "ACM-224",
      isProblem: true,
      problemType: "FAILING_CI",
      problemDescription: "CI check failed on acme/api-server: go vet compilation error in handler/grpc.go (line 89).",
      description: "Implements standard gRPC v1 health checking protocol so Envoy ingress can seamlessly route around terminating pods.",
      reviewers: [{ name: "Sara Khan", status: "WAITING_CI" }],
      commitsCount: 4,
      commentsCount: 4,
      historySummary: "Opened yesterday, CI build #912 failed 2h ago."
    },
    {
      id: 135,
      number: 135,
      title: "Improve GraphQL schema query complexity analyzer limiter",
      repo: "acme/api-server",
      author: "Aarav Mehta",
      authorId: "dev-aarav",
      branch: "perf/graphql-complexity-limit",
      state: "Merged",
      additions: 195,
      deletions: 110,
      ciStatus: "passing",
      reviewStatus: "Merged",
      ageDays: 0,
      openedDate: "6 days ago", // TIME RANGE CASE: Opened last week, merged today
      mergedToday: true,
      ageFormatted: "Merged today (08:45 UTC)",
      linkedTask: "ACM-210",
      isProblem: false,
      description: "Protects public GraphQL endpoint from deeply nested queries by calculating cost ast depth before execution.",
      reviewers: [{ name: "Sara Khan", status: "APPROVED" }],
      commitsCount: 5,
      commentsCount: 6,
      historySummary: "Opened 6 days ago (last week), approved yesterday, merged today."
    },
    {
      id: 140,
      number: 140,
      title: "Audit log streaming pipeline to S3 cold storage archive",
      repo: "acme/api-server",
      author: "Neha Gupta",
      authorId: "dev-neha",
      branch: "feat/audit-log-s3-stream",
      state: "Changes Requested",
      additions: 310,
      deletions: 40,
      ciStatus: "passing",
      reviewStatus: "Changes Requested",
      ageDays: 2,
      openedDate: "2 days ago",
      ageFormatted: "2 days ago",
      linkedTask: "ACM-198",
      isProblem: false,
      description: "Flushes batched security audit events to parquet files stored in AWS S3 with KMS client-side encryption.",
      reviewers: [{ name: "Sara Khan", status: "CHANGES_REQUESTED" }],
      commitsCount: 5,
      commentsCount: 8,
      historySummary: "Opened 2 days ago, changes requested on retry logic."
    },
    {
      id: 147,
      number: 147,
      title: "Add retry exponential backoff for external payment webhook notifications",
      repo: "acme/api-server",
      author: "Sara Khan",
      authorId: "dev-sara",
      branch: "fix/payment-webhook-backoff",
      state: "In Review",
      additions: 165,
      deletions: 35,
      ciStatus: "passing",
      reviewStatus: "In Review",
      ageDays: 1,
      openedDate: "Yesterday",
      ageFormatted: "Yesterday",
      linkedTask: "ACM-220",
      isProblem: false,
      description: "Ensures webhook notifications to merchant endpoints survive temporary network blips with jittered retries.",
      reviewers: [{ name: "Aarav Mehta", status: "IN_PROGRESS" }],
      commitsCount: 3,
      commentsCount: 2,
      historySummary: "Opened yesterday, review in progress."
    },
    {
      id: 156,
      number: 156,
      title: "Prometheus metrics instrumentation for Redis connection pool",
      repo: "acme/api-server",
      author: "Aarav Mehta",
      authorId: "dev-aarav",
      branch: "telemetry/redis-pool-metrics",
      state: "Open",
      additions: 140,
      deletions: 20,
      ciStatus: "passing",
      reviewStatus: "In Review",
      ageDays: 1,
      openedDate: "Yesterday",
      ageFormatted: "Yesterday",
      linkedTask: "ACM-228",
      isProblem: false,
      description: "Exports pool exhaustion and eviction metrics to Prometheus scraper for alert threshold evaluation.",
      reviewers: [{ name: "Arjun Patel", status: "PENDING" }],
      commitsCount: 2,
      commentsCount: 1,
      historySummary: "Opened yesterday, awaiting Arjun's review."
    },

    // ----------------- acme/web-app PRs -----------------
    {
      id: 152,
      number: 152,
      title: "Migrate client routing to declarative data router v6",
      repo: "acme/web-app",
      author: "Leo Zhang",
      authorId: "dev-leo",
      branch: "refactor/declarative-data-router",
      state: "In Review",
      additions: 460,
      deletions: 210,
      ciStatus: "passing",
      reviewStatus: "Waiting (4d)",
      ageDays: 4,
      openedDate: "4 days ago",
      ageFormatted: "4 days ago",
      linkedTask: "ACM-226",
      isProblem: true,
      problemType: "STALE_REVIEW", // PROBLEM 2: Stale PR in Repo 2
      problemDescription: "PR waiting 4 days for review in acme/web-app. Reviewer Priya Nair assigned.",
      description: "Transitions SPA navigation tree to loader/action architecture with prefetching on link hover.",
      reviewers: [{ name: "Priya Nair", status: "PENDING" }],
      commitsCount: 6,
      commentsCount: 2,
      historySummary: "Opened 4 days ago, waiting 4 days for review."
    },
    {
      id: 155,
      number: 155,
      title: "Redesign client analytics pipeline and offline event queue",
      repo: "acme/web-app",
      author: "Elena Rostova",
      authorId: "dev-elena",
      branch: "feat/analytics-offline-pipeline",
      state: "Open",
      additions: 1410,
      deletions: 410, // PROBLEM 4: Large 1,820-line PR in Repo 2
      ciStatus: "passing",
      reviewStatus: "In Review",
      ageDays: 1,
      openedDate: "Yesterday",
      ageFormatted: "Yesterday",
      linkedTask: "ACM-230",
      isProblem: true,
      problemType: "LARGE_PR",
      problemDescription: "PR exceeds size threshold (+1,410/-410 = 1,820 lines) in acme/web-app. High risk of review stagnation.",
      description: "IndexedDB persistent buffer for user interaction telemetry. Batches uploads with compression.",
      reviewers: [{ name: "Priya Nair", status: "IN_PROGRESS" }],
      commitsCount: 8,
      commentsCount: 5,
      historySummary: "Opened yesterday (+1,820 lines), undergoing lead review."
    },
    {
      id: 145,
      number: 145,
      title: "Fix race condition in client notification queue deduplication",
      repo: "acme/web-app",
      author: "Vikram Rao",
      authorId: "dev-vikram",
      branch: "fix/toast-dedup-race",
      state: "Open", // PROBLEM 5: Done in Jira (ACM-204) but PR still open in Repo 2!
      additions: 125,
      deletions: 50,
      ciStatus: "passing",
      reviewStatus: "Changes Requested",
      ageDays: 2,
      openedDate: "2 days ago",
      ageFormatted: "2 days ago",
      linkedTask: "ACM-204",
      isProblem: true,
      problemType: "TASK_MISMATCH",
      problemDescription: "Linked Jira task ACM-204 is marked DONE, but this PR is still OPEN with unaddressed review comments in acme/web-app.",
      description: "Guards against toast flood when reconnecting to live WebSocket telemetry stream.",
      reviewers: [{ name: "Elena Rostova", status: "CHANGES_REQUESTED" }],
      commitsCount: 3,
      commentsCount: 7,
      historySummary: "Opened 2 days ago, Jira ticket marked Done prematurely."
    },
    {
      id: 149,
      number: 149,
      title: "Implement WebSocket sync for live dashboard telemetry",
      repo: "acme/web-app",
      author: "Vikram Rao",
      authorId: "dev-vikram",
      branch: "feat/ws-live-telemetry",
      state: "In Review",
      additions: 420,
      deletions: 85,
      ciStatus: "passing",
      reviewStatus: "Cross-Repo Review",
      ageDays: 1,
      openedDate: "Yesterday",
      ageFormatted: "Yesterday",
      linkedTask: "ACM-201",
      isProblem: false,
      // CROSS-REPO REVIEW CASE: Aarav Mehta from Repo 1 reviews this PR in Repo 2!
      description: "Connects client dashboard to the real-time event bus via secure wss protocol with automatic exponential backoff reconnection.",
      reviewers: [
        { name: "Aarav Mehta", status: "APPROVED", isCrossRepo: true, homeRepo: "acme/api-server" },
        { name: "Priya Nair", status: "IN_PROGRESS" }
      ],
      commitsCount: 4,
      commentsCount: 9,
      historySummary: "Opened yesterday, architectural cross-repo review by Aarav Mehta."
    },
    {
      id: 136,
      number: 136,
      title: "Implement responsive mobile navigation drawer and touch gestures",
      repo: "acme/web-app",
      author: "Priya Nair",
      authorId: "dev-priya",
      branch: "feat/mobile-nav-gestures",
      state: "Merged",
      additions: 340,
      deletions: 120,
      ciStatus: "passing",
      reviewStatus: "Merged",
      ageDays: 0,
      openedDate: "5 days ago", // TIME RANGE CASE: Opened last week, merged today
      mergedToday: true,
      ageFormatted: "Merged today (10:15 UTC)",
      linkedTask: "ACM-215",
      isProblem: false,
      description: "Full mobile drawer navigation support for responsive screen widths under 768px with smooth swipe transitions.",
      reviewers: [{ name: "Vikram Rao", status: "APPROVED" }],
      commitsCount: 6,
      commentsCount: 5,
      historySummary: "Opened 5 days ago (last week), approved yesterday, merged today."
    },
    {
      id: 150,
      number: 150,
      title: "Add dark mode design token system to UI kit component core",
      repo: "acme/web-app",
      author: "Priya Nair",
      authorId: "dev-priya",
      branch: "ui/design-tokens-dark-mode",
      state: "Approved",
      additions: 240,
      deletions: 95,
      ciStatus: "passing",
      reviewStatus: "Approved",
      ageDays: 1,
      openedDate: "Yesterday",
      ageFormatted: "Yesterday",
      linkedTask: "ACM-208",
      isProblem: false,
      description: "CSS custom properties refactor for mission-control dark and light theme palettes across all shared cards and tables.",
      reviewers: [{ name: "Maya Lin", status: "APPROVED" }],
      commitsCount: 5,
      commentsCount: 4,
      historySummary: "Opened yesterday, approved by Maya Lin."
    },
    {
      id: 151,
      number: 151,
      title: "Upgrade Vite and Tailwind dependencies to latest LTS",
      repo: "acme/web-app",
      author: "Maya Lin",
      authorId: "dev-maya",
      branch: "chore/vite-tailwind-upgrade",
      state: "Draft",
      additions: 85,
      deletions: 62,
      ciStatus: "passing",
      reviewStatus: "Draft",
      ageDays: 0,
      openedDate: "Today",
      ageFormatted: "Today",
      linkedTask: "ACM-212",
      isProblem: false,
      description: "Routine maintenance upgrade. 25% faster HMR build times in local dev environment.",
      reviewers: [],
      commitsCount: 2,
      commentsCount: 0,
      historySummary: "Opened today in draft."
    }
  ],

  // ~30 Commits across last 7 days
  commits: [
    { id: "c1", hash: "4a9f1b2", author: "Aarav Mehta", repo: "acme/api-server", message: "perf(graphql): memoize parsed query ast trees", time: "18m ago", day: "Today", lines: "+45/-12", linkedPr: 135 },
    { id: "c2", hash: "8f3a129", author: "Aarav Mehta", repo: "acme/api-server", message: "test(graphql): add depth complexity benchmark unit tests", time: "2h ago", day: "Today", lines: "+150/-98", linkedPr: 135 },
    { id: "c3", hash: "7c1e944", author: "Priya Nair", repo: "acme/web-app", message: "feat(nav): hook mobile drawer to global keyboard escape", time: "42m ago", day: "Today", lines: "+32/-8", linkedPr: 136 },
    { id: "c4", hash: "9b22a01", author: "Priya Nair", repo: "acme/web-app", message: "style(tokens): export dark mode hex constants to tailwind config", time: "3h ago", day: "Today", lines: "+208/-87", linkedPr: 150 },
    { id: "c5", hash: "3e55d81", author: "Sara Khan", repo: "acme/api-server", message: "refactor(pg): separate direct pool from pgbouncer read replicas", time: "1h ago", day: "Today", lines: "+165/-35", linkedPr: 147 },
    { id: "c6", hash: "5a10f92", author: "Arjun Patel", repo: "acme/api-server", message: "feat(grpc): register health proto service descriptor", time: "2h ago", day: "Today", lines: "+290/-65", linkedPr: 143 },
    { id: "c7", hash: "1d84b72", author: "Vikram Rao", repo: "acme/web-app", message: "feat(ws): wire ping-pong heartbeat every 30s", time: "1h ago", day: "Today", lines: "+95/-20", linkedPr: 149 },
    { id: "c8", hash: "6b39c01", author: "Maya Lin", repo: "acme/web-app", message: "build(deps): bump vite from 5.1.0 to 5.4.2", time: "5h ago", day: "Today", lines: "+85/-62", linkedPr: 151 },
    { id: "c9", hash: "2e48f10", author: "Elena Rostova", repo: "acme/web-app", message: "feat(analytics): add indexeddb queue writer with transaction mutex", time: "3h ago", day: "Today", lines: "+640/-180", linkedPr: 155 },
    { id: "c10", hash: "8a11b93", author: "Priya Nair", repo: "acme/web-app", message: "fix(ssr): wrap window.matchMedia check in useEffect", time: "Yesterday", day: "Yesterday", lines: "+78/-22", linkedPr: 150 },
    { id: "c11", hash: "4d77e20", author: "Neha Gupta", repo: "acme/api-server", message: "docs(audit): add parquet compression ratio benchmarks", time: "Yesterday", day: "Yesterday", lines: "+120/-10", linkedPr: 140 },
    { id: "c12", hash: "9f01c84", author: "Vikram Rao", repo: "acme/web-app", message: "refactor(ws): handle reconnect queue backpressure", time: "Yesterday", day: "Yesterday", lines: "+325/-65", linkedPr: 149 },
    { id: "c13", hash: "7a83d19", author: "Aarav Mehta", repo: "acme/api-server", message: "telemetry(redis): export pool buffer usage gauge", time: "Yesterday", day: "Yesterday", lines: "+140/-20", linkedPr: 156 },
    { id: "c14", hash: "3c99f02", author: "Elena Rostova", repo: "acme/web-app", message: "perf(queue): gzip offline analytics batch payloads", time: "Yesterday", day: "Yesterday", lines: "+770/-230", linkedPr: 155 },
    { id: "c15", hash: "1b22e77", author: "Vikram Rao", repo: "acme/web-app", message: "fix(toast): clear pending timeout on unmount", time: "2 days ago", day: "2 days ago", lines: "+125/-50", linkedPr: 145 },
    { id: "c16", hash: "5e44a90", author: "Rohan Das", repo: "acme/api-server", message: "feat(jwt): add RS256 signature verification cache", time: "3 days ago", day: "3 days ago", lines: "+380/-145", linkedPr: 142 },
    { id: "c17", hash: "9d18c33", author: "Rohan Das", repo: "acme/api-server", message: "infra(otel): configure gRPC client interceptors", time: "3 days ago", day: "3 days ago", lines: "+440/-110", linkedPr: 142 },
    { id: "c18", hash: "2a77b81", author: "Leo Zhang", repo: "acme/web-app", message: "refactor(routes): declare layout route loaders", time: "4 days ago", day: "4 days ago", lines: "+460/-210", linkedPr: 152 },
    { id: "c19", hash: "8f55c21", author: "Priya Nair", repo: "acme/web-app", message: "feat(nav): add swipe dismiss gesture handler", time: "5 days ago", day: "5 days ago", lines: "+180/-40", linkedPr: 136 },
    { id: "c20", hash: "6d09e14", author: "Aarav Mehta", repo: "acme/api-server", message: "feat(graphql): add token bucket query cost accumulator", time: "6 days ago", day: "6 days ago", lines: "+195/-110", linkedPr: 135 }
  ],

  // 10 Jira-Style Tasks across both repos
  tasks: [
    {
      id: "ACM-198",
      key: "ACM-198",
      title: "Zero-downtime database failover drills & S3 audit log pipeline",
      status: "In Review",
      priority: "High",
      dueDate: "In 2 days",
      assignee: "Neha Gupta",
      assigneeId: "dev-neha",
      repo: "acme/api-server",
      linkedPrId: 140,
      description: "Perform simulated RDS primary instance failover and confirm audit events stream without packet drops.",
      progress: "60% done: PR #140 has changes requested."
    },
    {
      id: "ACM-206",
      key: "ACM-206",
      title: "Migrate auth service from session cookies to JWT v2",
      status: "In Review",
      priority: "High",
      dueDate: "Due Friday",
      assignee: "Rohan Das",
      assigneeId: "dev-rohan",
      repo: "acme/api-server",
      linkedPrId: 142,
      description: "Stateless authentication layer for multi-region scale. Deprecates sticky sessions on ALB.",
      progress: "85% done: PR #142 waiting for lead review."
    },
    {
      id: "ACM-210",
      key: "ACM-210",
      title: "Evaluate ClickHouse for audit log aggregation and fast queries",
      status: "Done",
      priority: "Medium",
      dueDate: "Yesterday",
      assignee: "Aarav Mehta",
      assigneeId: "dev-aarav",
      repo: "acme/api-server",
      linkedPrId: 135,
      description: "Benchmark query latency for 100M security audit events on 3-node ClickHouse cluster.",
      progress: "100% done: PR #135 merged today."
    },
    {
      id: "ACM-220",
      key: "ACM-220",
      title: "Payment webhook notification backoff retry policy",
      status: "In Progress",
      priority: "High",
      dueDate: "Tomorrow",
      assignee: "Sara Khan",
      assigneeId: "dev-sara",
      repo: "acme/api-server",
      linkedPrId: 147,
      description: "Implement full jitter exponential retry for external merchant webhooks.",
      progress: "70% done: PR #147 in review."
    },
    {
      id: "ACM-224",
      key: "ACM-224",
      title: "Envoy ingress gRPC health check integration",
      status: "In Progress",
      priority: "Urgent",
      dueDate: "Today",
      assignee: "Arjun Patel",
      assigneeId: "dev-arjun",
      repo: "acme/api-server",
      linkedPrId: 143,
      description: "Wire Envoy proxy active health checking with gRPC backend service descriptors.",
      progress: "40% done: PR #143 failing CI build."
    },
    {
      id: "ACM-201",
      key: "ACM-201",
      title: "Investigate memory leak in WebSocket client container",
      status: "In Progress",
      priority: "Urgent",
      dueDate: "Overdue (Yesterday)", // PROBLEM 7: Overdue task in Repo 2
      assignee: "Vikram Rao",
      assigneeId: "dev-vikram",
      repo: "acme/web-app",
      linkedPrId: 149,
      isOverdue: true,
      description: "Web client memory consumption ramps up to 450MB over 4 hours. Heap profile points to unclosed event listeners.",
      progress: "50% done: PR #149 reviewed by Aarav Mehta, awaiting Priya's sign-off."
    },
    {
      id: "ACM-204",
      key: "ACM-204",
      title: "Webhook client notification toast sync",
      status: "Done", // PROBLEM 5: Done in Jira but PR still open in Repo 2!
      priority: "High",
      dueDate: "3 days ago",
      assignee: "Vikram Rao",
      assigneeId: "dev-vikram",
      repo: "acme/web-app",
      linkedPrId: 145,
      isMismatch: true,
      mismatchReason: "Task is marked DONE in Jira, but PR #145 in acme/web-app is still OPEN with unaddressed review comments.",
      description: "Prevent duplicated toast popups when WebSocket reconnects following client sleep.",
      progress: "Jira marked 100% complete, but Git telemetry shows open PR #145."
    },
    {
      id: "ACM-208",
      key: "ACM-208",
      title: "Design token export script and dark mode theme system",
      status: "In Progress",
      priority: "Medium",
      dueDate: "In 3 days",
      assignee: "Priya Nair",
      assigneeId: "dev-priya",
      repo: "acme/web-app",
      linkedPrId: 150,
      description: "Synchronize Figma color variables with Tailwind theme definitions for dark and light mission control modes.",
      progress: "85% done: PR #150 approved."
    },
    {
      id: "ACM-215",
      key: "ACM-215",
      title: "Fix Safari flexbox rendering glitch in navigation drawer",
      status: "Done",
      priority: "Low",
      dueDate: "Yesterday",
      assignee: "Priya Nair",
      assigneeId: "dev-priya",
      repo: "acme/web-app",
      linkedPrId: 136,
      description: "Ensure mobile drawer renders without horizontal scrollbar on iOS WebKit browsers.",
      progress: "100% done: verified & PR #136 merged to main today."
    },
    {
      id: "ACM-226",
      key: "ACM-226",
      title: "Declarative data router migration for telemetry pages",
      status: "In Review",
      priority: "Medium",
      dueDate: "Due Friday",
      assignee: "Leo Zhang",
      assigneeId: "dev-leo",
      repo: "acme/web-app",
      linkedPrId: 152,
      description: "Convert manual route switches to React Router data loaders.",
      progress: "75% done: PR #152 waiting for review for 4 days."
    },
    {
      id: "ACM-230",
      key: "ACM-230",
      title: "Client offline analytics persistent event buffer",
      status: "In Progress",
      priority: "High",
      dueDate: "In 2 days",
      assignee: "Elena Rostova",
      assigneeId: "dev-elena",
      repo: "acme/web-app",
      linkedPrId: 155,
      description: "Store telemetry events in IndexedDB when offline and stream with compression on reconnection.",
      progress: "45% done: large PR #155 opened."
    }
  ],

  // 6 Calendar Meetings for Today and Tomorrow
  meetings: [
    {
      id: "m-1",
      title: "Platform & App Architecture Sitrep Stand-up",
      day: "Today",
      dayFormatted: "Today, Nov 22",
      time: "09:30 - 09:45 UTC",
      startHour: 9.5,
      durationHours: 0.25,
      attendees: ["AM", "PN", "RD", "SK", "VR", "AP", "ER"],
      attendeeNames: ["Aarav Mehta", "Priya Nair", "Rohan Das", "Sara Khan", "Vikram Rao", "Arjun Patel", "Elena Rostova"],
      repo: "both",
      link: "https://meet.google.com/acm-all-sync",
      type: "Standup"
    },
    {
      id: "m-2",
      title: "Sprint 42 Mid-Sprint Health Check",
      day: "Today",
      dayFormatted: "Today, Nov 22",
      time: "14:00 - 14:30 UTC",
      startHour: 14,
      durationHours: 0.5,
      attendees: ["AM", "PN", "SK", "ER"],
      attendeeNames: ["Aarav Mehta", "Priya Nair", "Sara Khan", "Elena Rostova"],
      repo: "both",
      link: "https://meet.google.com/acm-sprint-check",
      type: "Planning"
    },
    {
      id: "m-3",
      title: "1:1 Sync: Aarav & Rohan (Backend Health)",
      day: "Today",
      dayFormatted: "Today, Nov 22",
      time: "16:00 - 16:30 UTC",
      startHour: 16,
      durationHours: 0.5,
      attendees: ["AM", "RD"],
      attendeeNames: ["Aarav Mehta", "Rohan Das"],
      repo: "acme/api-server",
      link: "https://meet.google.com/acm-one-on-one",
      type: "1:1"
    },
    {
      id: "m-4",
      title: "Design System Review: Dark Tokens & A11y",
      day: "Tomorrow",
      dayFormatted: "Tomorrow, Nov 23",
      time: "10:00 - 10:45 UTC",
      startHour: 10,
      durationHours: 0.75,
      attendees: ["PN", "VR", "LZ"],
      attendeeNames: ["Priya Nair", "Vikram Rao", "Leo Zhang"],
      repo: "acme/web-app",
      link: "https://meet.google.com/acm-design-rev",
      type: "Design"
    },
    {
      id: "m-5",
      title: "Architecture Review: Cross-Repo Telemetry WebSocket",
      day: "Tomorrow",
      dayFormatted: "Tomorrow, Nov 23",
      time: "11:30 - 12:15 UTC",
      startHour: 11.5,
      durationHours: 0.75,
      attendees: ["AM", "VR", "SK", "ER"],
      attendeeNames: ["Aarav Mehta", "Vikram Rao", "Sara Khan", "Elena Rostova"],
      repo: "both",
      link: "https://meet.google.com/acm-arch-rev",
      type: "Architecture"
    },
    {
      id: "m-6",
      title: "Customer Success Escalation & Offline Sync Triage",
      day: "Tomorrow",
      dayFormatted: "Tomorrow, Nov 23",
      time: "15:00 - 15:30 UTC",
      startHour: 15,
      durationHours: 0.5,
      attendees: ["ER", "VR", "AP"],
      attendeeNames: ["Elena Rostova", "Vikram Rao", "Arjun Patel"],
      repo: "both",
      link: "https://meet.google.com/acm-cs-triage",
      type: "Triage"
    }
  ],

  // Activity Feed
  activityFeed: [
    { id: "act-1", person: "Priya Nair", action: "merged PR #136 in acme/web-app", repo: "acme/web-app", time: "42m ago", prId: 136, type: "merged" },
    { id: "act-2", person: "Aarav Mehta", action: "merged PR #135 in acme/api-server", repo: "acme/api-server", time: "1h ago", prId: 135, type: "merged" },
    { id: "act-3", person: "Aarav Mehta", action: "approved PR #149 (Cross-Repo Review) in acme/web-app", repo: "acme/web-app", time: "2h ago", prId: 149, type: "review" },
    { id: "act-4", person: "Arjun Patel", action: "encountered CI build failure on PR #143 in acme/api-server", repo: "acme/api-server", time: "2h ago", prId: 143, type: "ci" },
    { id: "act-5", person: "Elena Rostova", action: "opened large PR #155 (+1,820 lines) in acme/web-app", repo: "acme/web-app", time: "3h ago", prId: 155, type: "opened" },
    { id: "act-6", person: "Neha Gupta", action: "pushed commit 4d77e20 to PR #140 in acme/api-server", repo: "acme/api-server", time: "4h ago", prId: 140, type: "commit" },
    { id: "act-7", person: "Maya Lin", action: "created draft PR #151 in acme/web-app", repo: "acme/web-app", time: "5h ago", prId: 151, type: "draft" },
    { id: "act-8", person: "Sara Khan", action: "requested review on PR #147 in acme/api-server", repo: "acme/api-server", time: "Yesterday", prId: 147, type: "opened" },
    { id: "act-9", person: "Vikram Rao", action: "pushed commit 9f01c84 to PR #149 in acme/web-app", repo: "acme/web-app", time: "Yesterday", prId: 149, type: "commit" },
    { id: "act-10", person: "Leo Zhang", action: "waiting for review on PR #152 (4 days) in acme/web-app", repo: "acme/web-app", time: "4 days ago", prId: 152, type: "stale" }
  ],

  // Saved In-Memory Report History (Instant Reload)
  generatedReportHistory: [
    {
      id: "hist-1",
      title: "Team Sitrep (All Repos) — Today",
      type: "team",
      scope: "all",
      range: "today",
      targetPerson: "all",
      createdAt: "Today, 09:30 UTC"
    },
    {
      id: "hist-2",
      title: "acme/api-server Weekly Sitrep",
      type: "repo",
      scope: "acme/api-server",
      range: "week",
      targetPerson: "all",
      createdAt: "Today, 08:00 UTC"
    },
    {
      id: "hist-3",
      title: "Aarav Mehta (All Repos) — This Week",
      type: "person",
      scope: "all",
      range: "week",
      targetPerson: "Aarav Mehta",
      createdAt: "Yesterday, 17:00 UTC"
    }
  ],

  // Configurable Alert Thresholds & Settings
  settings: {
    stalePrDays: 3,
    largePrLines: 800,
    inactivityDays: 2,
    sitrepTime: "09:30 UTC",
    channels: {
      dashboard: true,
      email: true,
      slack: true
    },
    slackChannel: "#platform-sitrep"
  },

  // Integrations Status
  integrations: {
    github: { connected: true, account: "acme-engineering", lastSync: "14s ago" },
    jira: { connected: true, host: "acme.atlassian.net", project: "Platform & Core (ACM)" },
    slack: { connected: true, workspace: "acme-hq", channel: "#platform-sitrep" },
    gcal: { connected: true, calendar: "Platform Core Team" }
  }
};

/* ============================================================================
   2. APPLICATION STATE
   ============================================================================ */
const STATE = {
  currentRole: "pm",
  currentDev: "Aarav Mehta",
  selectedScope: "all",
  currentTheme: "dark",
  onboardingStep: 1,
  profileRepoFilter: "all",
  prViewMode: "card",
  prFilters: {
    state: "all",
    author: "all",
    repo: "all",
    search: ""
  },
  feedFilters: {
    repo: "all",
    person: "all"
  },
  activeReport: null
};

/* ============================================================================
   3. DYNAMIC REPO MEMBERSHIP DERIVATION
   Rule: "Membership of a repo is derived from activity (authoring or reviewing
   there), not from a manual list."
   ============================================================================ */
function getDevRepos(devName) {
  const repos = new Set();
  
  MOCK_DATA.pullRequests.forEach(pr => {
    if (pr.author === devName) repos.add(pr.repo);
    if (pr.reviewers && pr.reviewers.some(r => r.name === devName)) {
      repos.add(pr.repo);
    }
  });

  MOCK_DATA.commits.forEach(c => {
    if (c.author === devName) repos.add(c.repo);
  });

  if (repos.size === 0) {
    const dev = MOCK_DATA.developers.find(d => d.name === devName);
    if (dev && dev.primaryRepo) repos.add(dev.primaryRepo);
  }

  return Array.from(repos);
}

function isDevActiveInRepo(devName, repo) {
  if (repo === "all") return true;
  return getDevRepos(devName).includes(repo);
}

function filterByGlobalScope(items) {
  if (STATE.selectedScope === "all") return items;
  return items.filter(item => {
    if (item.repo) {
      if (item.repo === "both") return true;
      return item.repo === STATE.selectedScope;
    }
    return true;
  });
}

function getRepoTagHtml(repo) {
  if (repo === "acme/api-server") {
    return `<span class="repo-tag repo-tag-api"><span class="repo-dot"></span>api-server</span>`;
  } else if (repo === "acme/web-app") {
    return `<span class="repo-tag repo-tag-web"><span class="repo-dot"></span>web-app</span>`;
  } else if (repo === "both") {
    return `<span class="repo-tag repo-tag-api"><span class="repo-dot"></span>api-server</span> <span class="repo-tag repo-tag-web"><span class="repo-dot"></span>web-app</span>`;
  }
  return `<span class="repo-tag mono">${repo}</span>`;
}

/* ============================================================================
   3b. CUSTOM SVG STROKE-ANIMATED DROPDOWN ENGINE
   ============================================================================ */

const RC_DROPDOWN_HANDLERS = {};

function escapeAttr(str) {
  return String(str)
    .replace(/&/g, "&amp;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;");
}

/**
 * buildRcDropdown(options)
 * Returns an HTML string for a custom SVG stroke-animated dropdown component.
 *
 * @param {object} opts
 * @param {string}   opts.id           - Unique id for this dropdown instance
 * @param {string}   opts.selected     - Currently selected value
 * @param {Array}    opts.items        - [{value, label}]
 * @param {string}   [opts.onchange]   - JS expression called with VALUE, e.g. "applyPrFilter('state', VALUE)"
 * @param {string}   [opts.extraCls]   - Extra CSS classes for the wrapper div
 * @param {boolean}  [opts.alignRight] - Align menu to right edge
 * @param {boolean}  [opts.monoTrigger]- Use mono-style transparent trigger
 * @param {string}   [opts.title]      - Optional tooltip title
 */
function buildRcDropdown({ id, selected, items, onchange = "", extraCls = "", alignRight = false, monoTrigger = false, title = "" }) {
  const selectedItem = items.find(i => i.value === selected) || items[0] || { value: "", label: "" };
  const menuCls = alignRight ? "rc-dropdown-menu align-right" : "rc-dropdown-menu";
  RC_DROPDOWN_HANDLERS[id] = onchange;

  const rowsHtml = items.map(item => `
    <div class="rc-dropdown-item ${item.value === selectedItem.value ? 'selected' : ''}"
         role="option"
         aria-selected="${item.value === selectedItem.value ? 'true' : 'false'}"
         data-value="${escapeAttr(item.value)}"
         data-rc-action="dropdown-select" data-rc-id="${escapeAttr(id)}">
      <span class="rc-dropdown-item-label">${item.label}</span>
      <svg class="rc-check" viewBox="0 0 24 24"><polyline points="20 6 9 17 4 12"/></svg>
    </div>
  `).join("");

  return `
    <div class="rc-dropdown ${extraCls}" id="${escapeAttr(id)}" data-selected="${escapeAttr(selectedItem.value)}"${title ? ` title="${escapeAttr(title)}"` : ""}>
      <button class="rc-dropdown-trigger${monoTrigger ? ' mono-trigger' : ''}"
              data-rc-action="dropdown-toggle" data-rc-id="${escapeAttr(id" type="button" aria-haspopup="listbox" aria-expanded="false">
        <span class="rc-dropdown-label">${selectedItem.label}</span>
        <svg class="rc-dropdown-chevron" viewBox="0 0 24 24">
          <polyline points="6 9 12 15 18 9"/>
        </svg>
      </button>

      <div class="${menuCls}" role="listbox">
        <!-- SVG shadow layer -->
        <svg class="rc-dropdown-shadow-svg" width="0" height="0" viewBox="0 0 0 0" aria-hidden="true">
          <path class="rc-shadow-path" style="fill:#000000; opacity:0.55; filter:blur(10px)" d=""/>
        </svg>

        <!-- SVG animated border frame (speech-bubble with top pointer notch) -->
        <svg class="rc-dropdown-svg" aria-hidden="true" xmlns="http://www.w3.org/2000/svg">
          <path class="rc-border1" id="${escapeAttr(id)}-b1" d=""/>
          <path class="rc-border2" id="${escapeAttr(id)}-b2" d=""/>
        </svg>

        <!-- Actual option rows -->
        <div class="rc-dropdown-items" id="${escapeAttr(id)}-items">
          ${rowsHtml}
        </div>
      </div>
    </div>
  `;
}

/** Toggle open/close a custom dropdown */
function rcToggleDropdown(id) {
  const el = document.getElementById(id);
  if (!el) return;
  const isExpanded = el.classList.contains("expanded");
  // Close all others first
  document.querySelectorAll(".rc-dropdown.expanded").forEach(d => {
    if (d.id !== id) rcCloseDropdown(d.id);
  });
  if (isExpanded) {
    rcCloseDropdown(id);
  } else {
    rcOpenDropdown(id);
  }
}

function rcOpenDropdown(id) {
  const el = document.getElementById(id);
  if (!el) return;
  // Compute SVG paths & perimeters before adding .expanded so stroke-dashoffset animates cleanly
  rcUpdateSvgFrame(id);
  void el.offsetWidth;
  el.classList.add("expanded");
  const trigger = el.querySelector(".rc-dropdown-trigger");
  if (trigger) trigger.setAttribute("aria-expanded", "true");
}

function rcCloseDropdown(id) {
  const el = document.getElementById(id);
  if (!el) return;
  el.classList.remove("expanded");
  const trigger = el.querySelector(".rc-dropdown-trigger");
  if (trigger) trigger.setAttribute("aria-expanded", "false");
}

/** Redraws the two SVG border paths (speech-bubble with top caret) to frame the items container */
function rcUpdateSvgFrame(id) {
  const el = document.getElementById(id);
  if (!el) return;
  const menu = el.querySelector(".rc-dropdown-menu");
  const items = el.querySelector(".rc-dropdown-items");
  const svgEl = el.querySelector(".rc-dropdown-svg");
  const shadowSvg = el.querySelector(".rc-dropdown-shadow-svg");
  const shadowPath = el.querySelector(".rc-shadow-path");
  if (!menu || !items || !svgEl) return;

  const W = Math.max(items.offsetWidth || menu.offsetWidth || 190, 120);
  const H = Math.max(items.offsetHeight || 40, 36);
  const N = 7; // top pointer notch height
  const totalH = H + N;
  const r = 8; // corner radius
  const alignRight = menu.classList.contains("align-right");
  const caretX = alignRight ? Math.max(W / 2, W - 28) : Math.min(W / 2, 28);
  const midX = W / 2;

  svgEl.setAttribute("viewBox", `0 0 ${W} ${totalH}`);
  svgEl.setAttribute("width", W);
  svgEl.setAttribute("height", totalH);

  if (shadowSvg && shadowPath) {
    shadowSvg.setAttribute("viewBox", `0 0 ${W} ${totalH}`);
    shadowSvg.setAttribute("width", W);
    shadowSvg.setAttribute("height", totalH);
    const fullPath = `M ${caretX},0 L ${caretX + N},${N} L ${W - r},${N} Q ${W},${N} ${W},${N + r} L ${W},${totalH - r} Q ${W},${totalH} ${W - r},${totalH} L ${r},${totalH} Q 0,${totalH} 0,${totalH - r} L 0,${N + r} Q 0,${N} ${r},${N} L ${caretX - N},${N} Z`;
    shadowPath.setAttribute("d", fullPath);
  }

  const b1 = el.querySelector(`#${id}-b1`);
  const b2 = el.querySelector(`#${id}-b2`);
  if (!b1 || !b2) return;

  // Split path into two halves for simultaneous stroke-dashoffset drawing
  // border1: bottom-mid -> left -> up -> top-left -> caret tip
  const path1 = `M ${midX},${totalH} L ${r},${totalH} Q 0,${totalH} 0,${totalH - r} L 0,${N + r} Q 0,${N} ${r},${N} L ${caretX - N},${N} L ${caretX},0`;
  // border2: caret tip -> top-right -> down -> right -> bottom-mid
  const path2 = `M ${caretX},0 L ${caretX + N},${N} L ${W - r},${N} Q ${W},${N} ${W},${N + r} L ${W},${totalH - r} Q ${W},${totalH} ${W - r},${totalH} L ${midX},${totalH}`;

  b1.setAttribute("d", path1);
  b2.setAttribute("d", path2);

  const p1 = Math.ceil(b1.getTotalLength ? b1.getTotalLength() : W + H + N);
  const p2 = Math.ceil(b2.getTotalLength ? b2.getTotalLength() : W + H + N);
  menu.style.setProperty("--rc-p1", p1);
  menu.style.setProperty("--rc-p2", p2);
}

/** Syncs a dropdown's visual selection without triggering its onchange callback */
function rcSetDropdownValue(id, value) {
  const el = document.getElementById(id);
  if (!el) return;
  el.setAttribute("data-selected", value);
  let matchedLabel = "";
  el.querySelectorAll(".rc-dropdown-item").forEach(item => {
    const isSelected = item.getAttribute("data-value") === value;
    item.classList.toggle("selected", isSelected);
    item.setAttribute("aria-selected", isSelected ? "true" : "false");
    if (isSelected) {
      const lbl = item.querySelector(".rc-dropdown-item-label");
      matchedLabel = lbl ? lbl.textContent.trim() : item.textContent.trim();
    }
  });
  const label = el.querySelector(".rc-dropdown-label");
  if (label && matchedLabel) {
    label.textContent = matchedLabel;
  }
}

/** Called when user clicks a dropdown option */
function rcDropdownSelect(id, itemEl) {
  const el = document.getElementById(id);
  if (!el || !itemEl) return;

  const value = itemEl.getAttribute("data-value");
  rcSetDropdownValue(id, value);

  const handler = RC_DROPDOWN_HANDLERS[id];
  if (typeof handler === "function") {
    handler(value);
  } else if (typeof handler === "string" && handler.trim()) {
    const expr = handler.replace(/VALUE/g, JSON.stringify(value));
    try {
      // eslint-disable-next-line no-new-func
      new Function(expr)();
    } catch (e) {
      console.warn("rcDropdown onchange error:", e);
    }
  }

  rcCloseDropdown(id);
}

/** Global outside-click handler for all custom dropdowns */
document.addEventListener("click", (e) => {
  if (!e.target.closest(".rc-dropdown")) {
    document.querySelectorAll(".rc-dropdown.expanded").forEach(d => rcCloseDropdown(d.id));
  }
});

/** Escape key closes any open dropdown */
document.addEventListener("keydown", (e) => {
  if (e.key === "Escape") {
    document.querySelectorAll(".rc-dropdown.expanded").forEach(d => rcCloseDropdown(d.id));
  }
});

/* ============================================================================
   4. ROUTER & GLOBAL SEARCH
   ============================================================================ */
function initRouter() {
  window.addEventListener("hashchange", handleRoute);
  
  if (!window.location.hash || window.location.hash === "#/") {
    window.location.hash = "#/dashboard";
  } else {
    handleRoute();
  }
}

function initScopeSwitcher() {
  const mount = document.getElementById("global-scope-mount");
  if (!mount) return;

  mount.innerHTML = buildRcDropdown({
    id: "global-scope-select",
    selected: STATE.selectedScope,
    monoTrigger: true,
    title: "Select Global Repository Scope",
    items: [
      { value: "all", label: "All repos (2)" },
      { value: "acme/api-server", label: "acme/api-server" },
      { value: "acme/web-app", label: "acme/web-app" }
    ],
    onchange: (val) => {
      STATE.selectedScope = val;
      showToast(`Global Scope set to: ${STATE.selectedScope === 'all' ? 'All repos' : STATE.selectedScope}`);
      handleRoute();
    }
  });
}

function handleGlobalSearch(query) {
  const q = query.trim().toLowerCase();
  if (!q) return;

  const hash = window.location.hash || "#/dashboard";
  if (hash.startsWith("#/prs")) {
    STATE.prFilters.search = q;
    renderPullRequestsScreen(document.getElementById("app-view"));
  } else if (hash.startsWith("#/dashboard")) {
    // Quick filter activity feed
    const feed = document.querySelectorAll(".feed-item");
    feed.forEach(item => {
      const text = item.textContent.toLowerCase();
      item.style.display = text.includes(q) ? "flex" : "none";
    });
  }
}

function handleRoute() {
  const hash = window.location.hash || "#/dashboard";
  const [route, queryString] = hash.split("?");
  const params = new URLSearchParams(queryString || "");

  closeMobileSidebar();

  if (STATE.currentRole === "developer") {
    if (route === "#/team" || route === "#/onboarding" || route === "#/settings") {
      window.location.hash = "#/developer";
      return;
    }
  }

  updateTopbarTitle(route);
  updateActiveNavLink(route);

  const scopeDropdown = document.getElementById("global-scope-select");
  if (scopeDropdown && scopeDropdown.getAttribute("data-selected") !== STATE.selectedScope) {
    rcSetDropdownValue("global-scope-select", STATE.selectedScope);
  }

  const container = document.getElementById("app-view");
  if (!container) return;

  switch (route) {
    case "#/login":
      renderLoginScreen(container);
      break;
    case "#/onboarding":
      renderOnboardingScreen(container);
      break;
    case "#/dashboard":
      renderDashboardScreen(container);
      break;
    case "#/team":
      renderTeamScreen(container);
      break;
    case "#/developer":
      const devName = params.get("dev") || (STATE.currentRole === "developer" ? STATE.currentDev : "Aarav Mehta");
      renderDeveloperProfileScreen(container, devName);
      break;
    case "#/prs":
      renderPullRequestsScreen(container);
      break;
    case "#/tasks":
      renderTasksBoardScreen(container);
      break;
    case "#/calendar":
      renderCalendarScreen(container);
      break;
    case "#/reports":
      renderReportsScreen(container);
      break;
    case "#/settings":
      renderSettingsScreen(container);
      break;
    default:
      renderDashboardScreen(container);
      break;
  }
}

function updateTopbarTitle(route) {
  const titleEl = document.getElementById("page-title");
  if (!titleEl) return;

  const titles = {
    "#/login": "Authentication",
    "#/onboarding": "Workspace Setup & Integrations",
    "#/dashboard": STATE.currentRole === "pm" ? "Mission Control Dashboard" : "My Work Dashboard",
    "#/team": "Engineering Team Roster",
    "#/developer": "Developer Profile & Sitrep",
    "#/prs": "Pull Requests Telemetry",
    "#/tasks": "Jira Tasks & Alignment Board",
    "#/calendar": "Calendar & My Day",
    "#/reports": "Sitrep Digests & Delivery",
    "#/settings": "System Thresholds & Alerts"
  };

  titleEl.textContent = titles[route] || "Mission Control";
}

function updateActiveNavLink(route) {
  const links = document.querySelectorAll(".nav-link");
  links.forEach(link => {
    const href = link.getAttribute("href");
    const isMatch = href === route || (href === "#/settings" && route === "#/onboarding");
    if (isMatch) {
      link.classList.add("active");
    } else {
      link.classList.remove("active");
    }
  });
}

/* ============================================================================
   5. ROLE SWITCHER & SIDEBAR CONTROLLER
   ============================================================================ */
function initRoleSwitcher() {
  const roleBtnPm = document.getElementById("role-btn-pm");
  const roleBtnDev = document.getElementById("role-btn-dev");
  const devMount = document.getElementById("dev-select-mount");

  if (devMount) {
    devMount.innerHTML = buildRcDropdown({
      id: "dev-select",
      selected: STATE.currentDev,
      alignRight: true,
      title: "Select Developer Profile",
      items: MOCK_DATA.developers.map(dev => ({
        value: dev.name,
        label: `${dev.name} (${dev.role.split(' ')[0]})`
      })),
      onchange: (val) => {
        STATE.currentDev = val;
        updateUserDisplay();
        handleRoute();
        showToast(`Switched developer view to ${STATE.currentDev}`);
      }
    });
  }

  roleBtnPm.addEventListener("click", () => switchRole("pm"));
  roleBtnDev.addEventListener("click", () => switchRole("developer"));
}

function switchRole(role) {
  STATE.currentRole = role;
  const roleBtnPm = document.getElementById("role-btn-pm");
  const roleBtnDev = document.getElementById("role-btn-dev");
  const devMount = document.getElementById("dev-select-mount");

  if (role === "pm") {
    roleBtnPm.classList.add("active");
    roleBtnDev.classList.remove("active");
    if (devMount) devMount.style.display = "none";
    showToast("Role switched: Viewing as Project Manager (Team-wide view)");
  } else {
    roleBtnDev.classList.add("active");
    roleBtnPm.classList.remove("active");
    if (devMount) devMount.style.display = "inline-flex";
    rcSetDropdownValue("dev-select", STATE.currentDev);
    showToast(`Role switched: Viewing as Developer (${STATE.currentDev})`);
  }

  updateUserDisplay();
  renderSidebarNav();
  handleRoute();
}

function updateUserDisplay() {
  const avatar = document.getElementById("user-avatar-sm");
  const name = document.getElementById("user-name-display");
  const badge = document.getElementById("user-role-badge");

  if (STATE.currentRole === "pm") {
    avatar.textContent = "PM";
    avatar.style.background = "#253344";
    name.textContent = "Alex Morgan";
    badge.textContent = "Lead PM (Platform)";
  } else {
    const dev = MOCK_DATA.developers.find(d => d.name === STATE.currentDev) || MOCK_DATA.developers[0];
    avatar.textContent = dev.initials;
    avatar.style.background = dev.avatarColor;
    avatar.style.color = "#FFFFFF";
    name.textContent = dev.name;
    badge.textContent = dev.role;
  }
}

function renderSidebarNav() {
  const navContainer = document.getElementById("nav-menu");
  if (!navContainer) return;

  if (STATE.currentRole === "pm") {
    navContainer.innerHTML = `
      <div class="nav-section-title">Telemetry</div>
      <a href="#/dashboard" class="nav-link">
        <span class="nav-link-left">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor"><rect x="3" y="3" width="7" height="9"></rect><rect x="14" y="3" width="7" height="5"></rect><rect x="14" y="12" width="7" height="9"></rect><rect x="3" y="16" width="7" height="5"></rect></svg>
          Dashboard
        </span>
        <span class="nav-badge badge-red">4 Alerts</span>
      </a>

      <a href="#/team" class="nav-link">
        <span class="nav-link-left">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor"><path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"></path><circle cx="9" cy="7" r="4"></circle><path d="M23 21v-2a4 4 0 0 0-3-3.87"></path><path d="M16 3.13a4 4 0 0 1 0 7.75"></path></svg>
          Team Roster
        </span>
        <span class="nav-badge badge-amber">10 Devs</span>
      </a>

      <a href="#/prs" class="nav-link">
        <span class="nav-link-left">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor"><circle cx="18" cy="18" r="3"></circle><circle cx="6" cy="6" r="3"></circle><path d="M13 6h3a2 2 0 0 1 2 2v7"></path><line x1="6" y1="9" x2="6" y2="21"></line></svg>
          Pull Requests
        </span>
        <span class="nav-badge" style="background:var(--border);color:var(--text-muted);">13</span>
      </a>

      <a href="#/tasks" class="nav-link">
        <span class="nav-link-left">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor"><rect x="3" y="3" width="18" height="18" rx="2" ry="2"></rect><line x1="9" y1="3" x2="9" y2="21"></line></svg>
          Tasks Board
        </span>
        <span class="nav-badge badge-red">1 Mismatch</span>
      </a>

      <a href="#/calendar" class="nav-link">
        <span class="nav-link-left">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor"><rect x="3" y="4" width="18" height="18" rx="2" ry="2"></rect><line x1="16" y1="2" x2="16" y2="6"></line><line x1="8" y1="2" x2="8" y2="6"></line><line x1="3" y1="10" x2="21" y2="10"></line></svg>
          Calendar & Avail
        </span>
      </a>

      <div class="nav-section-title">Sitrep & Config</div>
      <a href="#/reports" class="nav-link">
        <span class="nav-link-left">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"></path><polyline points="14 2 14 8 20 8"></polyline><line x1="16" y1="13" x2="8" y2="13"></line><line x1="16" y1="17" x2="8" y2="17"></line><polyline points="10 9 9 9 8 9"></polyline></svg>
          Reports & Generator
        </span>
      </a>

      <a href="#/settings" class="nav-link">
        <span class="nav-link-left">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor"><circle cx="12" cy="12" r="3"></circle><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1 0 2.83 2 2 0 0 1-2.83 0l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-2 2 2 2 0 0 1-2-2v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83 0 2 2 0 0 1 0-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1-2-2 2 2 0 0 1 2-2h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 0-2.83 2 2 0 0 1 2.83 0l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 2-2 2 2 0 0 1 2 2v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 0 2 2 0 0 1 0 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 2 2 2 2 0 0 1-2 2h-.09a1.65 1.65 0 0 0-1.51 1z"></path></svg>
          Settings &amp; Integrations
        </span>
      </a>
    `;
  } else {
    navContainer.innerHTML = `
      <div class="nav-section-title">My Workspace</div>
      <a href="#/calendar" class="nav-link">
        <span class="nav-link-left">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor"><rect x="3" y="4" width="18" height="18" rx="2" ry="2"></rect><line x1="16" y1="2" x2="16" y2="6"></line><line x1="8" y1="2" x2="8" y2="6"></line><line x1="3" y1="10" x2="21" y2="10"></line></svg>
          My Day & Calendar
        </span>
      </a>

      <a href="#/prs" class="nav-link">
        <span class="nav-link-left">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor"><circle cx="18" cy="18" r="3"></circle><circle cx="6" cy="6" r="3"></circle><path d="M13 6h3a2 2 0 0 1 2 2v7"></path><line x1="6" y1="9" x2="6" y2="21"></line></svg>
          My Pull Requests
        </span>
      </a>

      <a href="#/tasks" class="nav-link">
        <span class="nav-link-left">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor"><rect x="3" y="3" width="18" height="18" rx="2" ry="2"></rect><line x1="9" y1="3" x2="9" y2="21"></line></svg>
          My Tasks
        </span>
      </a>

      <a href="#/developer" class="nav-link">
        <span class="nav-link-left">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor"><path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"></path><circle cx="12" cy="7" r="4"></circle></svg>
          My Profile & Sitrep
        </span>
      </a>
    `;
  }
}

/* ============================================================================
   6. SCREEN 1: LOGIN (FAKE)
   ============================================================================ */
function renderLoginScreen(container) {
  container.innerHTML = `
    <div class="login-screen-wrap">
      <div class="login-card" style="box-shadow:var(--shadow-floating); border-radius:var(--radius-lg);">
        <div class="login-header">
          <div class="brand-symbol" style="width:48px; height:48px; border-radius:14px; margin:0 auto 1.25rem;">
            <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4">
              <circle cx="12" cy="12" r="9"/>
              <line x1="12" y1="12" x2="12" y2="3"/>
              <line x1="12" y1="12" x2="19" y2="15"/>
              <circle cx="12" cy="12" r="2" fill="currentColor"/>
            </svg>
          </div>
          <h1 class="login-title">RollCall Sitrep</h1>
          <p class="login-sub">Work-visibility without meeting overhead or developer surveillance</p>
          <div style="margin-top:0.75rem;">
            <span class="badge-mock">PROTOTYPE — MOCK DATA</span>
          </div>
        </div>

        <form id="fake-login-form" data-rc-submit="nav-dashboard">
          <div style="margin-bottom: 1.25rem;">
            <label style="display:block; font-size:0.75rem; color:var(--text-muted); margin-bottom:0.4rem; font-weight:500;">Developer / PM Email</label>
            <input type="email" class="form-control" style="width:100%; border-radius:var(--radius-pill);" value="alex.pm@acme.dev" required>
          </div>

          <button type="button" class="btn btn-primary" style="width:100%; padding:0.75rem; font-size:0.88rem;" data-rc-action="nav" data-rc-hash="#/dashboard">
            Continue with GitHub
          </button>

          <div class="login-divider"><span>OR QUICK LAUNCH</span></div>

          <div style="display:flex; gap:0.75rem;">
            <button type="button" class="btn btn-secondary" style="flex:1;" data-rc-action="login-role" data-rc-role="pm" data-rc-hash="#/dashboard">
              Enter as PM
            </button>
            <button type="button" class="btn btn-secondary" style="flex:1;" data-rc-action="login-role" data-rc-role="developer" data-rc-hash="#/calendar">
              Enter as Developer
            </button>
          </div>
        </form>

        <div class="login-disclaimer">
          <strong>Privacy By Design:</strong> RollCall pulls activity signals from PRs and commits. It never ranks developers, logs keystrokes, or generates productivity scores.
        </div>
      </div>
    </div>
  `;
}

/* ============================================================================
   7. SCREEN 2: ONBOARDING SETUP (PM ONLY)
   ============================================================================ */
function renderOnboardingScreen(container) {
  let step = STATE.onboardingStep || 1;

  container.innerHTML = `
    <div class="onboarding-container">
      <div class="card section-head-card">
        <div class="card-header" style="margin-bottom:0.25rem;">
          <div class="card-title-group">
            <h2 class="card-title">RollCall Telemetry Onboarding</h2>
            <span class="pill pill-info">PM Setup Wizard</span>
          </div>
          <span class="mono muted" style="font-size:0.75rem;">Workspace: Acme Engineering (10 Engineers • 2 Repos)</span>
        </div>
        <p class="muted" style="font-size:0.82rem;">Connect your team's GitHub organization. Repositories and developer activity are indexed automatically.</p>
      </div>

      <div class="stepper-progress">
        <div class="step-node ${step >= 1 ? (step > 1 ? 'completed' : 'active') : ''}" data-rc-action="onboarding-step" data-rc-arg="1">
          <div class="step-circle">${step > 1 ? '✓' : '1'}</div>
          <span class="step-title">GitHub App</span>
        </div>
        <div class="step-node ${step >= 2 ? (step > 2 ? 'completed' : 'active') : ''}" data-rc-action="onboarding-step" data-rc-arg="2">
          <div class="step-circle">${step > 2 ? '✓' : '2'}</div>
          <span class="step-title">Select Repos</span>
        </div>
        <div class="step-node ${step >= 3 ? (step > 3 ? 'completed' : 'active') : ''}" data-rc-action="onboarding-step" data-rc-arg="3">
          <div class="step-circle">${step > 3 ? '✓' : '3'}</div>
          <span class="step-title">Team Roster</span>
        </div>
        <div class="step-node ${step >= 4 ? 'active' : ''}" data-rc-action="onboarding-step" data-rc-arg="4">
          <div class="step-circle">4</div>
          <span class="step-title">Data Ingestion</span>
        </div>
      </div>

      <div class="step-content-card" id="step-content-body">
        ${getOnboardingStepHtml(step)}
      </div>

      <div class="card">
        <div class="card-header">
          <h3 class="card-title">Connected Tool Ecosystem</h3>
          <span class="pill pill-neutral">Zero Developer Context Switching</span>
        </div>
        <div class="integrations-grid">
          <div class="integration-card connected">
            <div class="integration-meta">
              <div class="integration-icon">GH</div>
              <div>
                <div style="font-weight:600; font-size:0.85rem;">GitHub Organization</div>
                <div class="muted" style="font-size:0.72rem;">2 Repos connected • Webhooks live</div>
              </div>
            </div>
            <div style="display:flex; justify-content:space-between; align-items:center; margin-top:0.75rem;">
              <span class="pill pill-healthy">Connected</span>
              <button class="btn btn-sm btn-secondary" data-rc-action="toast" data-rc-arg="GitHub App is active.">Configure</button>
            </div>
          </div>

          <div class="integration-card ${MOCK_DATA.integrations.jira.connected ? 'connected' : ''}">
            <div class="integration-meta">
              <div class="integration-icon" style="color:#0052CC;">JR</div>
              <div>
                <div style="font-weight:600; font-size:0.85rem;">Jira Software</div>
                <div class="muted" style="font-size:0.72rem;">Sprint tasks, statuses & priorities</div>
              </div>
            </div>
            <div style="display:flex; justify-content:space-between; align-items:center; margin-top:0.75rem;">
              <span class="pill ${MOCK_DATA.integrations.jira.connected ? 'pill-healthy' : 'pill-neutral'}">${MOCK_DATA.integrations.jira.connected ? 'Connected' : 'Disconnected'}</span>
              <button class="btn btn-sm btn-secondary" data-rc-action="toggle-integration" data-rc-arg="jira">${MOCK_DATA.integrations.jira.connected ? 'Disconnect' : 'Connect'}</button>
            </div>
          </div>

          <div class="integration-card ${MOCK_DATA.integrations.slack.connected ? 'connected' : ''}">
            <div class="integration-meta">
              <div class="integration-icon" style="color:#ECB22E;">SL</div>
              <div>
                <div style="font-weight:600; font-size:0.85rem;">Slack App</div>
                <div class="muted" style="font-size:0.72rem;">#platform-sitrep morning digests</div>
              </div>
            </div>
            <div style="display:flex; justify-content:space-between; align-items:center; margin-top:0.75rem;">
              <span class="pill ${MOCK_DATA.integrations.slack.connected ? 'pill-healthy' : 'pill-neutral'}">${MOCK_DATA.integrations.slack.connected ? 'Connected' : 'Disconnected'}</span>
              <button class="btn btn-sm btn-secondary" data-rc-action="toggle-integration" data-rc-arg="slack">${MOCK_DATA.integrations.slack.connected ? 'Disconnect' : 'Connect'}</button>
            </div>
          </div>

          <div class="integration-card ${MOCK_DATA.integrations.gcal.connected ? 'connected' : ''}">
            <div class="integration-meta">
              <div class="integration-icon" style="color:#EA4335;">GC</div>
              <div>
                <div style="font-weight:600; font-size:0.85rem;">Google Calendar</div>
                <div class="muted" style="font-size:0.72rem;">Focus blocks & meeting load telemetry</div>
              </div>
            </div>
            <div style="display:flex; justify-content:space-between; align-items:center; margin-top:0.75rem;">
              <span class="pill ${MOCK_DATA.integrations.gcal.connected ? 'pill-healthy' : 'pill-neutral'}">${MOCK_DATA.integrations.gcal.connected ? 'Connected' : 'Disconnected'}</span>
              <button class="btn btn-sm btn-secondary" data-rc-action="toggle-integration" data-rc-arg="gcal">${MOCK_DATA.integrations.gcal.connected ? 'Disconnect' : 'Connect'}</button>
            </div>
          </div>
        </div>
      </div>
    </div>
  `;
}

function getOnboardingStepHtml(step) {
  if (step === 1) {
    return `
      <div>
        <h3 style="font-size:1.1rem; margin-bottom:0.4rem;">Step 1: Install GitHub App</h3>
        <p class="muted" style="font-size:0.82rem; margin-bottom:1.25rem;">RollCall reads pull requests, commit metadata, review timestamps, and CI check statuses across your organization.</p>
        
        <div style="background:var(--bg-card-subtle); border:1px solid var(--border); border-radius:var(--radius-md); padding:1.25rem; display:flex; align-items:center; justify-content:space-between;">
          <div style="display:flex; align-items:center; gap:1rem;">
            <div class="avatar-sm" style="background:#24292F; color:#FFF;">GH</div>
            <div>
              <div style="font-weight:600; font-size:0.88rem;">Acme Engineering Organization</div>
              <div class="mono muted" style="font-size:0.72rem;">app.github.com/apps/rollcall-telemetry</div>
            </div>
          </div>
          <button class="btn btn-primary" data-rc-action="toast" data-rc-arg="GitHub App connected.">
            <span class="pill pill-healthy" style="background:transparent; border:none; color:#FFF; padding:0;">✓ Installed & Active</span>
          </button>
        </div>

        <div style="display:flex; justify-content:flex-end; margin-top:1.5rem;">
          <button class="btn btn-primary" data-rc-action="onboarding-step" data-rc-arg="2">Proceed to Repositories &rarr;</button>
        </div>
      </div>
    `;
  } else if (step === 2) {
    return `
      <div>
        <h3 style="font-size:1.1rem; margin-bottom:0.4rem;">Step 2: Select Repositories to Track</h3>
        <p class="muted" style="font-size:0.82rem; margin-bottom:1.25rem;">2 repositories detected with active development across the Platform team.</p>

        <div style="display:flex; flex-direction:column; gap:0.75rem;">
          ${MOCK_DATA.repositories.map(repo => `
            <label style="display:flex; align-items:center; justify-content:space-between; background:var(--bg-card-subtle); border:1px solid var(--border); border-radius:var(--radius-md); padding:0.85rem 1rem; cursor:pointer;">
              <div style="display:flex; align-items:center; gap:0.75rem;">
                <input type="checkbox" checked style="width:16px; height:16px;">
                <span class="mono" style="font-weight:600; font-size:0.85rem;">${repo.name}</span>
                ${getRepoTagHtml(repo.name)}
              </div>
              <span class="mono muted" style="font-size:0.75rem;">default: ${repo.defaultBranch}</span>
            </label>
          `).join("")}
        </div>

        <div style="display:flex; justify-content:space-between; margin-top:1.5rem;">
          <button class="btn btn-secondary" data-rc-action="onboarding-step" data-rc-arg="1">&larr; Back</button>
          <button class="btn btn-primary" data-rc-action="onboarding-step" data-rc-arg="3">Confirm & Assign Team &rarr;</button>
        </div>
      </div>
    `;
  } else if (step === 3) {
    return `
      <div>
        <h3 style="font-size:1.1rem; margin-bottom:0.4rem;">Step 3: Verified Team Members (10 Engineers)</h3>
        <p class="muted" style="font-size:0.82rem; margin-bottom:1.25rem;">Repository membership is derived dynamically from authoring and reviewing activity.</p>

        <div style="display:grid; grid-template-columns:repeat(2, 1fr); gap:0.6rem; max-height:280px; overflow-y:auto; padding-right:4px;">
          ${MOCK_DATA.developers.map(dev => {
            const devRepos = getDevRepos(dev.name);
            return `
              <div style="display:flex; align-items:center; justify-content:space-between; background:var(--bg-card-subtle); border:1px solid var(--border); border-radius:var(--radius-md); padding:0.6rem 0.85rem;">
                <div style="display:flex; align-items:center; gap:0.65rem;">
                  <div class="avatar-sm" style="background:${dev.avatarColor}; color:#FFF; width:28px; height:28px; font-size:0.7rem;">${dev.initials}</div>
                  <div>
                    <div style="font-weight:600; font-size:0.8rem;">${dev.name}</div>
                    <div style="margin-top:2px;">${devRepos.map(r => getRepoTagHtml(r)).join(' ')}</div>
                  </div>
                </div>
                <span class="pill pill-healthy" style="font-size:0.62rem;">Active</span>
              </div>
            `;
          }).join("")}
        </div>

        <div style="display:flex; justify-content:space-between; margin-top:1.5rem;">
          <button class="btn btn-secondary" data-rc-action="onboarding-step" data-rc-arg="2">&larr; Back</button>
          <button class="btn btn-primary" data-rc-action="start-ingestion">Start 30-Day Historical Sync &rarr;</button>
        </div>
      </div>
    `;
  } else {
    return `
      <div>
        <h3 style="font-size:1.1rem; margin-bottom:0.4rem;">Step 4: Ingesting Multi-Repo Telemetry</h3>
        <p class="muted" style="font-size:0.82rem; margin-bottom:1.25rem;">Correlating acme/api-server and acme/web-app git branches, reviews, and Jira issues.</p>

        <div class="fake-progress-bar-wrap">
          <div class="fake-progress-bar-fill" id="sync-progress-fill" style="width: 100%;"></div>
        </div>

        <div style="display:flex; justify-content:space-between; font-size:0.75rem; color:var(--text-muted); margin-bottom:1.5rem;" class="mono">
          <span id="sync-status-text">Ingestion complete: 10 engineers, 2 repositories, 13 PRs, 10 Tasks correlated.</span>
          <span id="sync-pct-text">100% READY</span>
        </div>

        <div style="display:flex; justify-content:flex-end;">
          <button class="btn btn-primary" data-rc-action="nav" data-rc-hash="#/dashboard">
            Launch Sitrep Dashboard &rarr;
          </button>
        </div>
      </div>
    `;
  }
}

function goToOnboardingStep(step) {
  STATE.onboardingStep = step;
  renderOnboardingScreen(document.getElementById("app-view"));
}

function toggleIntegration(key) {
  MOCK_DATA.integrations[key].connected = !MOCK_DATA.integrations[key].connected;
  renderOnboardingScreen(document.getElementById("app-view"));
  showToast(`${key.toUpperCase()} integration state toggled.`);
}

function startDataIngestion() {
  goToOnboardingStep(4);
  const fill = document.getElementById("sync-progress-fill");
  const status = document.getElementById("sync-status-text");
  const pct = document.getElementById("sync-pct-text");
  
  if (fill) fill.style.width = "0%";
  if (pct) pct.textContent = "0%";

  let p = 0;
  const interval = setInterval(() => {
    p += 25;
    if (fill) fill.style.width = p + "%";
    if (pct) pct.textContent = p + "%";
    if (status) {
      if (p === 25) status.textContent = "Parsing acme/api-server commit hashes & branches...";
      if (p === 50) status.textContent = "Reconciling acme/web-app Jira keys & cross-repo reviews...";
      if (p === 75) status.textContent = "Evaluating review turnaround & CI failure rates...";
      if (p >= 100) status.textContent = "Ingestion complete: Multi-repo telemetry active.";
    }
    if (p >= 100) {
      clearInterval(interval);
      showToast("Historical multi-repo data indexed!");
    }
  }, 250);
}

/* ============================================================================
   8. SCREEN 3: DASHBOARD (MINIMALIST & EASY TO UNDERSTAND)
   Directly inspired by Image 1's top hero metric cards and clean layout!
   ============================================================================ */
function renderDashboardScreen(container) {
  const isAllRepos = STATE.selectedScope === "all";

  // Filter items by selected scope
  const scopedPrs = filterByGlobalScope(MOCK_DATA.pullRequests);
  const scopedTasks = filterByGlobalScope(MOCK_DATA.tasks);
  
  // Calculate aggregate metrics
  const prsMergedToday = scopedPrs.filter(pr => pr.state === "Merged" && pr.mergedToday).length;
  const prsWaitingReview = scopedPrs.filter(pr => pr.state === "In Review" || (pr.reviewStatus && pr.reviewStatus.includes("Waiting"))).length;
  const openBlockers = scopedPrs.filter(pr => pr.ciStatus === "failing" || pr.problemType === "STALE_REVIEW").length;
  const tasksAtRisk = scopedTasks.filter(t => t.isOverdue || t.isMismatch).length;

  // Repos metrics for the All repos summary row
  const apiPrs = MOCK_DATA.pullRequests.filter(p => p.repo === "acme/api-server");
  const webPrs = MOCK_DATA.pullRequests.filter(p => p.repo === "acme/web-app");

  const apiMerged = apiPrs.filter(p => p.state === "Merged").length;
  const webMerged = webPrs.filter(p => p.state === "Merged").length;

  const apiBlockers = apiPrs.filter(p => p.ciStatus === "failing" || p.problemType === "STALE_REVIEW").length;
  const webBlockers = webPrs.filter(p => p.ciStatus === "failing" || p.problemType === "STALE_REVIEW").length;

  const mergedPrs = scopedPrs.filter(p => p.state === "Merged");
  const inProgressPrs = scopedPrs.filter(p => p.state === "Open" || p.state === "In Review" || p.state === "Draft");
  const blockerPrs = scopedPrs.filter(p => p.ciStatus === "failing" || p.problemType === "STALE_REVIEW" || p.state === "Changes Requested");

  container.innerHTML = `
    <!-- 1. Operational Header & Unified 4-Column KPI Bar -->
    <div class="hero-mission-deck">
      <div class="hero-deck-header">
        <div class="hero-deck-title-group">
          <h1>${STATE.currentRole === 'pm' ? 'Engineering Sitrep' : STATE.currentDev + ' · Sitrep'}</h1>
          <div class="hero-deck-sub">${MOCK_DATA.workspace.name} · ${isAllRepos ? '2 repositories' : STATE.selectedScope} · Synced 14s ago</div>
        </div>
        <div class="hero-deck-actions">
          <button class="btn btn-primary" data-rc-action="open-report-modal">Compose Sitrep</button>
        </div>
      </div>

      <!-- Unified Horizontal KPI Container with 1px Vertical Hairlines -->
      <div class="kpi-unified-bar">
        <div class="kpi-cell">
          <div class="kpi-label-row"><span class="dot dot-green"></span>Merged today</div>
          <div class="kpi-value">${prsMergedToday}</div>
          <div class="kpi-sub">PR #135, PR #136 shipped</div>
        </div>

        <div class="kpi-cell">
          <div class="kpi-label-row"><span class="dot dot-amber"></span>Waiting review</div>
          <div class="kpi-value">${prsWaitingReview}</div>
          <div class="kpi-sub">PR #142 (4d), PR #152 (4d)</div>
        </div>

        <div class="kpi-cell">
          <div class="kpi-label-row"><span class="dot dot-red"></span>Open blockers</div>
          <div class="kpi-value">${openBlockers}</div>
          <div class="kpi-sub">Failing CI (#143) &amp; Stale</div>
        </div>

        <div class="kpi-cell">
          <div class="kpi-label-row"><span class="dot dot-red"></span>Tasks at risk</div>
          <div class="kpi-value">${tasksAtRisk}</div>
          <div class="kpi-sub">Mismatch (ACM-204) + Overdue</div>
        </div>
      </div>
    </div>

    <!-- 2. Inline Standup Digest Card (Shipped / In Progress / Blockers + Copy for Slack) -->
    <div class="standup-digest-card">
      <div class="standup-digest-header">
        <div>
          <h2 class="card-title">Daily Standup Digest</h2>
          <span class="muted" style="font-size:0.75rem;">Auto-compiled from GitHub &amp; Jira activity · 09:30 UTC</span>
        </div>
        <button class="btn btn-sm btn-secondary" data-rc-action="copy-standup">Copy for Slack</button>
      </div>
      <div class="standup-digest-grid">
        <div class="digest-col">
          <div class="digest-col-title"><span class="dot dot-green"></span>Shipped (${mergedPrs.length})</div>
          <ul class="digest-list">
            ${mergedPrs.slice(0, 3).map(p => `
              <li>
                <span class="digest-text">${p.author.split(' ')[0]}: ${p.title}</span>
                <button class="evidence-link" data-rc-action="open-pr" data-rc-arg="${p.id}">#${p.number}</button>
              </li>
            `).join("") || '<li class="muted">No PRs merged in scope</li>'}
          </ul>
        </div>
        <div class="digest-col">
          <div class="digest-col-title"><span class="dot dot-amber"></span>In Progress (${inProgressPrs.length})</div>
          <ul class="digest-list">
            ${inProgressPrs.slice(0, 3).map(p => `
              <li>
                <span class="digest-text">${p.author.split(' ')[0]}: ${p.title}</span>
                <button class="evidence-link" data-rc-action="open-pr" data-rc-arg="${p.id}">#${p.number}</button>
              </li>
            `).join("") || '<li class="muted">No active PRs</li>'}
          </ul>
        </div>
        <div class="digest-col">
          <div class="digest-col-title"><span class="dot dot-red"></span>Blockers (${blockerPrs.length})</div>
          <ul class="digest-list">
            ${blockerPrs.slice(0, 3).map(p => `
              <li>
                <span class="digest-text">${p.ciStatus === 'failing' ? 'CI fail' : 'Stale 4d'}: ${p.title}</span>
                <button class="evidence-link" data-rc-action="open-pr" data-rc-arg="${p.id}">#${p.number}</button>
              </li>
            `).join("") || '<li class="muted">No open blockers</li>'}
          </ul>
        </div>
      </div>
    </div>

    <!-- 3. All Repos Summary Row (shown only in All Repos mode) -->
    ${isAllRepos ? `
      <div class="repo-summary-grid">
        <div class="repo-summary-card">
          <div>
            <div class="repo-sum-header">
              <span class="repo-tag repo-tag-api"><span class="repo-dot"></span>acme/api-server</span>
              <span class="mono muted" style="font-size:0.72rem;">5 engineers</span>
            </div>
            <div class="repo-sum-title">Backend &amp; Data Services</div>
          </div>
          <div class="repo-sum-metrics">
            <div class="repo-sum-metric-item">
              <span class="repo-sum-val">${apiPrs.filter(p => p.state !== 'Merged').length}</span>
              <span class="repo-sum-lbl">Open PRs</span>
            </div>
            <div class="repo-sum-metric-item">
              <span class="repo-sum-val">${apiBlockers}</span>
              <span class="repo-sum-lbl">Blockers</span>
            </div>
            <div class="repo-sum-metric-item">
              <span class="repo-sum-val">${apiMerged}</span>
              <span class="repo-sum-lbl">Merged week</span>
            </div>
          </div>
        </div>

        <div class="repo-summary-card">
          <div>
            <div class="repo-sum-header">
              <span class="repo-tag repo-tag-web"><span class="repo-dot"></span>acme/web-app</span>
              <span class="mono muted" style="font-size:0.72rem;">5 engineers</span>
            </div>
            <div class="repo-sum-title">Web Application &amp; UI</div>
          </div>
          <div class="repo-sum-metrics">
            <div class="repo-sum-metric-item">
              <span class="repo-sum-val">${webPrs.filter(p => p.state !== 'Merged').length}</span>
              <span class="repo-sum-lbl">Open PRs</span>
            </div>
            <div class="repo-sum-metric-item">
              <span class="repo-sum-val">${webBlockers}</span>
              <span class="repo-sum-lbl">Blockers</span>
            </div>
            <div class="repo-sum-metric-item">
              <span class="repo-sum-val">${webMerged}</span>
              <span class="repo-sum-lbl">Merged week</span>
            </div>
          </div>
        </div>
      </div>
    ` : ''}

    <!-- 4. Analytics Grid: Donut Status Overview + 7-Day PR Velocity Chart -->
    <div class="analytics-grid-modern">
      ${renderDonutStatusChart()}

      <div class="card" style="margin-bottom:0;">
        <div class="card-header">
          <div>
            <h3 class="card-title">7-Day PR Velocity</h3>
            <span class="muted" style="font-size:0.75rem;">Daily merged PRs vs team average</span>
          </div>
          <span class="pill pill-neutral">7 days</span>
        </div>
        <div class="chart-container" id="velocity-chart-container">
          ${renderPrsMergedBarChart()}
          <div class="chart-tooltip" id="velocity-chart-tooltip"></div>
        </div>
      </div>
    </div>

    <!-- 5. Needs Attention List with Repo Tags -->
    <div class="card attention-card">
      <div class="card-header">
        <div class="card-title-group">
          <h2 class="card-title">Needs Attention</h2>
          <span class="pill pill-danger"><span class="dot dot-red"></span>Action required</span>
        </div>
        <span class="mono muted" style="font-size:0.72rem;">Git &amp; Jira cross-verification</span>
      </div>

      <div class="attention-list">
        ${renderNeedsAttentionList()}
      </div>
    </div>

    <!-- 6. Today's Team Stand-up (Grouped by Repo First, then Person) -->
    <div class="card standup-card">
      <div class="card-header">
        <div class="card-title-group">
          <h2 class="card-title">Stand-up Breakdown by Repository</h2>
          <span class="pill pill-neutral"><span class="dot dot-green"></span>Git-grounded</span>
        </div>
        <div class="standup-header-actions">
          <span class="mono muted" style="font-size:0.75rem;">09:30 UTC</span>
          <button class="btn btn-sm btn-secondary" data-rc-action="open-report-modal">Generate Sitrep</button>
        </div>
      </div>

      <p class="muted" style="font-size:0.78rem; margin-bottom:1rem;">
        Grouped by repository, then by engineer. Click any evidence tag to inspect the underlying PR or task.
      </p>

      <div class="dev-standup-list">
        ${renderStandupGroupedByRepoAndPerson()}
      </div>
    </div>

    <!-- 6. Activity Feed Card (Chronological, filterable by repo & person) -->
    <div class="card activity-feed-card">
      <div class="card-header">
        <div class="card-title-group">
          <h3 class="card-title">Live Activity Feed</h3>
          <span class="pill pill-neutral">Chronological Telemetry</span>
        </div>
        <div class="feed-filters-bar">
          ${buildRcDropdown({
            id: "feed-repo-filter",
            selected: STATE.feedFilters.repo,
            alignRight: true,
            items: [
              { value: "all", label: "All Repos" },
              { value: "acme/api-server", label: "acme/api-server" },
              { value: "acme/web-app", label: "acme/web-app" }
            ],
            onchange: "updateFeedFilter('repo', VALUE)"
          })}

          ${buildRcDropdown({
            id: "feed-person-filter",
            selected: STATE.feedFilters.person,
            alignRight: true,
            items: [
              { value: "all", label: "All Engineers" },
              ...MOCK_DATA.developers.map(d => ({ value: d.name, label: d.name }))
            ],
            onchange: "updateFeedFilter('person', VALUE)"
          })}
        </div>
      </div>

      <div class="feed-items-list" id="activity-feed-container">
        ${renderActivityFeedItems()}
      </div>
    </div>
  `;
}

function renderDonutStatusChart() {
  const scopedPrs = filterByGlobalScope(MOCK_DATA.pullRequests);
  const total = scopedPrs.length;

  const merged = scopedPrs.filter(p => p.state === "Merged").length;
  const inReview = scopedPrs.filter(p => p.state === "In Review" || (p.reviewStatus && p.reviewStatus.includes("Waiting"))).length;
  const openDraft = scopedPrs.filter(p => p.state === "Open" || p.state === "Draft").length;
  const blockers = scopedPrs.filter(p => p.ciStatus === "failing" || p.problemType === "STALE_REVIEW").length;

  // Circumference of circle with r=45 is 2 * PI * 45 = 282.74
  const c = 282.74;
  const gap = 2.5;
  const seg = (count) => {
    if (total === 0 || count === 0) return 0;
    return Math.max(0, (count / total) * c - gap);
  };

  const pMerged = total > 0 ? (merged / total) * c : 0;
  const pReview = total > 0 ? (inReview / total) * c : 0;
  const pOpen = total > 0 ? (openDraft / total) * c : 0;

  const offMerged = 0;
  const offReview = -(pMerged);
  const offOpen = -(pMerged + pReview);
  const offBlock = -(pMerged + pReview + pOpen);

  return `
    <div class="donut-chart-card">
      <div class="card-header" style="margin-bottom:0.75rem;">
        <div>
          <h3 class="card-title">PR Status Distribution</h3>
          <span class="muted" style="font-size:0.75rem;">Current pull request states</span>
        </div>
      </div>

      <div class="donut-layout">
        <div class="donut-svg-wrap">
          <svg viewBox="0 0 120 120">
            <circle cx="60" cy="60" r="45" fill="none" stroke="var(--border-subtle)" stroke-width="10" />
            <circle cx="60" cy="60" r="45" fill="none" stroke="var(--accent-green)" stroke-width="10"
              stroke-dasharray="${seg(merged)} ${c}" stroke-dashoffset="${offMerged}" stroke-linecap="butt" />
            <circle cx="60" cy="60" r="45" fill="none" stroke="var(--accent-amber)" stroke-width="10"
              stroke-dasharray="${seg(inReview)} ${c}" stroke-dashoffset="${offReview}" stroke-linecap="butt" />
            <circle cx="60" cy="60" r="45" fill="none" stroke="#71717A" stroke-width="10"
              stroke-dasharray="${seg(openDraft)} ${c}" stroke-dashoffset="${offOpen}" stroke-linecap="butt" />
            <circle cx="60" cy="60" r="45" fill="none" stroke="var(--accent-red)" stroke-width="10"
              stroke-dasharray="${seg(blockers)} ${c}" stroke-dashoffset="${offBlock}" stroke-linecap="butt" />
          </svg>
          <div class="donut-center-metric">
            <div class="donut-center-val tabular-nums">${total}</div>
            <div class="donut-center-lbl" style="text-transform:none; font-size:11px;">PRs tracked</div>
          </div>
        </div>

        <div class="donut-legend">
          <div class="donut-legend-item">
            <div class="donut-legend-left">
              <span class="donut-dot" style="background:var(--accent-green);"></span>
              <span>Merged recently</span>
            </div>
            <span class="donut-val tabular-nums">${merged}</span>
          </div>
          <div class="donut-legend-item">
            <div class="donut-legend-left">
              <span class="donut-dot" style="background:var(--accent-amber);"></span>
              <span>In review</span>
            </div>
            <span class="donut-val tabular-nums">${inReview}</span>
          </div>
          <div class="donut-legend-item">
            <div class="donut-legend-left">
              <span class="donut-dot" style="background:#71717A;"></span>
              <span>Open &amp; draft</span>
            </div>
            <span class="donut-val tabular-nums">${openDraft}</span>
          </div>
          <div class="donut-legend-item">
            <div class="donut-legend-left">
              <span class="donut-dot" style="background:var(--accent-red);"></span>
              <span>Blockers &amp; failing CI</span>
            </div>
            <span class="donut-val tabular-nums">${blockers}</span>
          </div>
        </div>
      </div>

      <div class="donut-progress-strip">
        <div class="donut-strip-segment" style="width:${total > 0 ? (merged/total)*100 : 0}%; background:var(--accent-green);" title="Merged: ${merged}"></div>
        <div class="donut-strip-segment" style="width:${total > 0 ? (inReview/total)*100 : 0}%; background:var(--accent-amber);" title="In Review: ${inReview}"></div>
        <div class="donut-strip-segment" style="width:${total > 0 ? (openDraft/total)*100 : 0}%; background:#71717A;" title="Open & Draft: ${openDraft}"></div>
        <div class="donut-strip-segment" style="width:${total > 0 ? (blockers/total)*100 : 0}%; background:var(--accent-red);" title="Blockers: ${blockers}"></div>
      </div>
    </div>
  `;
}

function renderNeedsAttentionList() {
  const scope = STATE.selectedScope;
  const items = [];

  if (scope === "all" || scope === "acme/api-server") {
    items.push(`
      <div class="attention-item">
        <div class="attention-left">
          ${getRepoTagHtml("acme/api-server")}
          <span class="flag-badge flag-stale">STALE PR</span>
          <div class="attention-desc">
            PR #142 "Refactor auth middleware to JWT v2" is waiting for review for 4 days
          </div>
        </div>
        <div class="attention-meta">
          <span>Rohan Das</span>
          <span class="mono">4 days</span>
          <button class="btn-pill-action" data-rc-action="open-pr" data-rc-arg="142">View PR #142 ↗</button>
        </div>
      </div>
    `);
  }

  if (scope === "all" || scope === "acme/web-app") {
    items.push(`
      <div class="attention-item">
        <div class="attention-left">
          ${getRepoTagHtml("acme/web-app")}
          <span class="flag-badge flag-stale">STALE PR</span>
          <div class="attention-desc">
            PR #152 "Migrate client routing to declarative data router" waiting for review for 4 days
          </div>
        </div>
        <div class="attention-meta">
          <span>Leo Zhang</span>
          <span class="mono">4 days</span>
          <button class="btn-pill-action" data-rc-action="open-pr" data-rc-arg="152">View PR #152 ↗</button>
        </div>
      </div>
    `);
  }

  if (scope === "all" || scope === "acme/api-server") {
    items.push(`
      <div class="attention-item">
        <div class="attention-left">
          ${getRepoTagHtml("acme/api-server")}
          <span class="flag-badge flag-failing">FAILING CI</span>
          <div class="attention-desc">
            PR #143 "Integrate gRPC health check endpoints" CI failed on go vet compile error
          </div>
        </div>
        <div class="attention-meta">
          <span>Arjun Patel</span>
          <span class="mono">2h ago</span>
          <button class="btn-pill-action" data-rc-action="open-pr" data-rc-arg="143">View PR #143 ↗</button>
        </div>
      </div>
    `);
  }

  if (scope === "all" || scope === "acme/web-app") {
    items.push(`
      <div class="attention-item">
        <div class="attention-left">
          ${getRepoTagHtml("acme/web-app")}
          <span class="flag-badge flag-large">LARGE PR (1.8K)</span>
          <div class="attention-desc">
            PR #155 "Redesign client analytics pipeline" (+1,410/-410 = 1,820 lines) exceeds threshold
          </div>
        </div>
        <div class="attention-meta">
          <span>Elena Rostova</span>
          <span class="mono">Yesterday</span>
          <button class="btn-pill-action" data-rc-action="open-pr" data-rc-arg="155">View PR #155 ↗</button>
        </div>
      </div>
    `);
  }

  if (scope === "all" || scope === "acme/web-app") {
    items.push(`
      <div class="attention-item">
        <div class="attention-left">
          ${getRepoTagHtml("acme/web-app")}
          <span class="flag-badge flag-failing">JIRA MISMATCH</span>
          <div class="attention-desc">
            ACM-204 marked "Done" in Jira, but PR #145 is still Open with changes requested
          </div>
        </div>
        <div class="attention-meta">
          <span>Vikram Rao</span>
          <span class="mono">2 days</span>
          <button class="btn-pill-action" data-rc-action="open-task" data-rc-arg="ACM-204">Inspect ACM-204 ↗</button>
        </div>
      </div>
    `);
  }

  if (scope === "all" || scope === "acme/api-server") {
    items.push(`
      <div class="attention-item">
        <div class="attention-left">
          ${getRepoTagHtml("acme/api-server")}
          <span class="flag-badge flag-stale">NO GITHUB ACTIVITY</span>
          <div class="attention-desc">
            Rohan Das has had no commits or PR updates recorded for 3 days
          </div>
        </div>
        <div class="attention-meta">
          <span>Rohan Das</span>
          <span class="mono text-warning">3 days quiet</span>
          <a href="#/developer?dev=Rohan%20Das" class="btn-pill-action">Profile ↗</a>
        </div>
      </div>
    `);
  }

  if (scope === "all" || scope === "acme/web-app") {
    items.push(`
      <div class="attention-item">
        <div class="attention-left">
          ${getRepoTagHtml("acme/web-app")}
          <span class="flag-badge flag-failing">OVERDUE TASK</span>
          <div class="attention-desc">
            ACM-201 "Investigate memory leak in WebSocket client" was due yesterday
          </div>
        </div>
        <div class="attention-meta">
          <span>Vikram Rao</span>
          <span class="mono text-danger">Overdue 1d</span>
          <button class="btn-pill-action" data-rc-action="open-task" data-rc-arg="ACM-201">View Task ↗</button>
        </div>
      </div>
    `);
  }

  return items.length > 0 ? items.join("") : '<div class="muted" style="padding:0.75rem;">No active flags in this scope.</div>';
}

function renderStandupGroupedByRepoAndPerson() {
  const scope = STATE.selectedScope;
  const reposToShow = scope === "all" 
    ? ["acme/api-server", "acme/web-app"] 
    : [scope];

  return reposToShow.map(repo => {
    const activeDevsInRepo = MOCK_DATA.developers.filter(d => isDevActiveInRepo(d.name, repo));

    return `
      <div class="standup-repo-group">
        <div class="standup-repo-header">
          <div style="display:flex; align-items:center; gap:0.6rem;">
            ${getRepoTagHtml(repo)}
            <strong style="font-size:0.92rem;">${repo}</strong>
          </div>
          <span class="mono muted" style="font-size:0.72rem;">${activeDevsInRepo.length} Active Engineers</span>
        </div>

        <div>
          ${activeDevsInRepo.map(dev => renderDevStandupSection(dev, repo)).join("")}
        </div>
      </div>
    `;
  }).join("");
}

function renderDevStandupSection(dev, repo) {
  const devPrs = MOCK_DATA.pullRequests.filter(pr => pr.authorId === dev.id && pr.repo === repo);
  const devTasks = MOCK_DATA.tasks.filter(t => t.assigneeId === dev.id && t.repo === repo);
  
  const crossReviews = MOCK_DATA.pullRequests.filter(pr => 
    pr.repo === repo && 
    pr.reviewers && 
    pr.reviewers.some(r => r.name === dev.name && r.isCrossRepo)
  );

  const doneItems = [];
  const inProgressItems = [];
  const pendingItems = [];

  devPrs.filter(p => p.state === "Merged").forEach(p => {
    doneItems.push(`Merged "${p.title}" <button class="evidence-link" data-rc-action="open-pr" data-rc-arg="${p.id}">PR #${p.number}</button>`);
  });
  devTasks.filter(t => t.status === "Done").forEach(t => {
    doneItems.push(`Closed "${t.title}" <button class="evidence-link" data-rc-action="open-task" data-rc-arg="${t.key}">${t.key}</button>`);
  });

  devPrs.filter(p => p.state === "Open" || p.state === "Draft").forEach(p => {
    const isProblem = p.ciStatus === "failing";
    inProgressItems.push(`Working on "${p.title}" ${isProblem ? '<span class="flag-badge flag-failing">CI FAIL</span>' : ''} <button class="evidence-link" data-rc-action="open-pr" data-rc-arg="${p.id}">PR #${p.number}</button>`);
  });
  devTasks.filter(t => t.status === "In Progress").forEach(t => {
    inProgressItems.push(`Task: ${t.title} <button class="evidence-link" data-rc-action="open-task" data-rc-arg="${t.key}">${t.key}</button>`);
  });

  devPrs.filter(p => p.state === "In Review" || p.state === "Changes Requested").forEach(p => {
    pendingItems.push(`Awaiting review: "${p.title}" <button class="evidence-link" data-rc-action="open-pr" data-rc-arg="${p.id}">PR #${p.number}</button>`);
  });
  devTasks.filter(t => t.status === "To Do" || t.status === "In Review").forEach(t => {
    pendingItems.push(`Queued: ${t.title} <button class="evidence-link" data-rc-action="open-task" data-rc-arg="${t.key}">${t.key}</button>`);
  });

  crossReviews.forEach(p => {
    doneItems.push(`Architectural review on PR #${p.number} (${p.author}) <button class="evidence-link" data-rc-action="open-pr" data-rc-arg="${p.id}">PR #${p.number}</button>`);
  });

  if (dev.inactivityDays >= 3 && dev.primaryRepo === repo) {
    pendingItems.push(`<span class="text-warning">Notice: No GitHub activity recorded for 3 days.</span>`);
  }

  return `
    <div class="dev-standup-block">
      <div class="dev-standup-header">
        <div class="dev-identity">
          <div class="avatar-sm" style="background:${dev.avatarColor}; color:#FFF; width:28px; height:28px; font-size:0.7rem;">${dev.initials}</div>
          <div>
            <div class="dev-name" style="font-size:0.88rem;">${dev.name}</div>
            <div class="dev-role-sub">${dev.role}</div>
          </div>
        </div>
        <span class="pill ${dev.activeToday ? 'pill-healthy' : 'pill-warning'}" style="font-size:0.65rem;">
          ${dev.activeToday ? 'Active Today' : 'No GitHub activity (3d)'}
        </span>
      </div>

      <div class="standup-categories">
        <div class="standup-cat-col">
          <div class="cat-heading cat-done"><span>✓ DONE (${doneItems.length})</span></div>
          <ul class="cat-list">
            ${doneItems.length > 0 ? doneItems.map(item => `<li>${item}</li>`).join('') : '<li class="muted">No items closed</li>'}
          </ul>
        </div>

        <div class="standup-cat-col">
          <div class="cat-heading cat-progress"><span>⟳ IN PROGRESS (${inProgressItems.length})</span></div>
          <ul class="cat-list">
            ${inProgressItems.length > 0 ? inProgressItems.map(item => `<li>${item}</li>`).join('') : '<li class="muted">No open branches</li>'}
          </ul>
        </div>

        <div class="standup-cat-col">
          <div class="cat-heading cat-pending"><span>⏳ PENDING / BLOCKED (${pendingItems.length})</span></div>
          <ul class="cat-list">
            ${pendingItems.length > 0 ? pendingItems.map(item => `<li>${item}</li>`).join('') : '<li class="muted">No blockers</li>'}
          </ul>
        </div>
      </div>
    </div>
  `;
}

function renderActivityFeedItems() {
  let feed = MOCK_DATA.activityFeed;

  if (STATE.feedFilters.repo !== "all") {
    feed = feed.filter(f => f.repo === STATE.feedFilters.repo);
  }
  if (STATE.feedFilters.person !== "all") {
    feed = feed.filter(f => f.person === STATE.feedFilters.person);
  }

  if (feed.length === 0) {
    return `<div class="muted" style="padding:1rem; text-align:center;">No activity matching selected filters.</div>`;
  }

  return feed.map(item => {
    const dev = MOCK_DATA.developers.find(d => d.name === item.person);
    return `
      <div class="feed-item">
        <div class="feed-item-left">
          <div class="avatar-sm" style="width:26px; height:26px; font-size:0.68rem; background:${dev ? dev.avatarColor : '#444'}; color:#FFF;">
            ${dev ? dev.initials : 'DV'}
          </div>
          <div class="feed-item-desc">
            <strong>${item.person}</strong> ${item.action}
          </div>
        </div>
        <div style="display:flex; align-items:center; gap:0.5rem; flex-shrink:0;">
          ${getRepoTagHtml(item.repo)}
          <span class="mono muted" style="font-size:0.72rem;">${item.time}</span>
          ${item.prId ? `<button class="evidence-link" data-rc-action="open-pr" data-rc-arg="${item.prId}">PR #${item.prId}</button>` : ''}
        </div>
      </div>
    `;
  }).join("");
}

function updateFeedFilter(type, value) {
  STATE.feedFilters[type] = value;
  const container = document.getElementById("activity-feed-container");
  if (container) container.innerHTML = renderActivityFeedItems();
}

function renderPrsMergedBarChart() {
  const days = ["Fri", "Sat", "Sun", "Mon", "Tue", "Wed", "Today"];
  const isApi = STATE.selectedScope === "acme/api-server";
  const isWeb = STATE.selectedScope === "acme/web-app";

  let values = [2, 0, 1, 3, 2, 4, 2];
  if (isApi) values = [1, 0, 1, 2, 1, 2, 1];
  if (isWeb) values = [1, 0, 0, 1, 1, 2, 1];

  const maxVal = 5;
  const chartHeight = 135;
  const baselineY = 160;
  const barWidth = 26;
  const gap = 46;

  const avg = values.reduce((a, b) => a + b, 0) / values.length;
  const avgY = baselineY - (avg / maxVal) * chartHeight;

  const bars = values.map((val, idx) => {
    const barH = Math.max(val === 0 ? 2 : 0, (val / maxVal) * chartHeight);
    const x = 42 + idx * gap;
    const y = baselineY - barH;
    const isToday = idx === values.length - 1;
    const fill = isToday ? "#FAFAFA" : "var(--border-hover)";
    const label = `${days[idx]}: ${val} PR${val === 1 ? '' : 's'} merged`;

    return `
      <g class="velocity-bar-group"
         data-rc-hover-label="${label}" data-rc-hover-x="${x + barWidth / 2}" data-rc-hover-y="${y}"
         data-rc-hover-out="1">
        <rect x="${x - 6}" y="20" width="${barWidth + 12}" height="145" fill="transparent" />
        <rect class="velocity-bar-rect" x="${x}" y="${y}" width="${barWidth}" height="${barH}" rx="4" fill="${fill}" />
        <text x="${x + barWidth / 2}" y="180" font-family="var(--font-mono)" font-size="10.5" fill="var(--text-subtle)" text-anchor="middle">${days[idx]}</text>
      </g>
    `;
  }).join("");

  return `
    <svg class="svg-chart" viewBox="0 0 380 198" preserveAspectRatio="xMidYMid meet">
      <!-- Subtle Horizontal Gridlines -->
      <line x1="34" y1="160" x2="365" y2="160" stroke="var(--border)" stroke-width="1" />
      <line x1="34" y1="106" x2="365" y2="106" stroke="var(--border-subtle)" stroke-width="1" />
      <line x1="34" y1="52" x2="365" y2="52" stroke="var(--border-subtle)" stroke-width="1" />
      <text x="26" y="163" font-family="var(--font-mono)" font-size="9.5" fill="var(--text-subtle)" text-anchor="end">0</text>
      <text x="26" y="109" font-family="var(--font-mono)" font-size="9.5" fill="var(--text-subtle)" text-anchor="end">2</text>
      <text x="26" y="55" font-family="var(--font-mono)" font-size="9.5" fill="var(--text-subtle)" text-anchor="end">4</text>

      <!-- Dashed Team Average Line -->
      <line x1="34" y1="${avgY.toFixed(1)}" x2="365" y2="${avgY.toFixed(1)}" stroke="var(--text-subtle)" stroke-width="1" stroke-dasharray="4,4" />
      <text x="364" y="${(avgY - 5).toFixed(1)}" font-family="var(--font-mono)" font-size="9" fill="var(--text-muted)" text-anchor="end">avg ${avg.toFixed(1)}</text>

      ${bars}
    </svg>
  `;
}

function showVelocityTooltip(evt, text, svgX, svgY) {
  const container = document.getElementById("velocity-chart-container");
  const tooltip = document.getElementById("velocity-chart-tooltip");
  if (!container || !tooltip) return;
  const svg = container.querySelector("svg");
  if (!svg) return;
  const rect = svg.getBoundingClientRect();
  const cRect = container.getBoundingClientRect();
  const left = (svgX / 380) * rect.width + (rect.left - cRect.left);
  const top = (svgY / 198) * rect.height + (rect.top - cRect.top) - 8;
  tooltip.textContent = text;
  tooltip.style.left = `${left}px`;
  tooltip.style.top = `${top}px`;
  tooltip.classList.add("visible");
}

function hideVelocityTooltip() {
  const tooltip = document.getElementById("velocity-chart-tooltip");
  if (tooltip) tooltip.classList.remove("visible");
}

function copyStandupForSlack() {
  const scopedPrs = filterByGlobalScope(MOCK_DATA.pullRequests);
  const shipped = scopedPrs.filter(p => p.state === "Merged").slice(0, 4);
  const inProg = scopedPrs.filter(p => p.state === "Open" || p.state === "In Review").slice(0, 4);
  const blockers = scopedPrs.filter(p => p.ciStatus === "failing" || p.problemType === "STALE_REVIEW");

  const lines = [
    `*RollCall Daily Sitrep* (${STATE.selectedScope === 'all' ? 'All Repos' : STATE.selectedScope})`,
    "",
    `*Shipped (${shipped.length}):*`,
    ...shipped.map(p => `• ${p.author}: ${p.title} (#${p.number})`),
    "",
    `*In Progress (${inProg.length}):*`,
    ...inProg.map(p => `• ${p.author}: ${p.title} (#${p.number})`),
    "",
    `*Blockers (${blockers.length}):*`,
    ...(blockers.length ? blockers.map(p => `• ${p.ciStatus === 'failing' ? 'CI Fail' : 'Stale 4d'} — ${p.title} (#${p.number})`) : ["• None"])
  ].join("\n");

  if (navigator.clipboard && navigator.clipboard.writeText) {
    navigator.clipboard.writeText(lines).catch(() => {});
  }
  showToast("Copied standup digest for Slack", "success");
}

function renderReviewTurnaroundLineChart() {
  const points = [
    { day: "Fri", val: 18 },
    { day: "Sat", val: 19 },
    { day: "Sun", val: 20 },
    { day: "Mon", val: 22 },
    { day: "Tue", val: 24 },
    { day: "Wed", val: 32 },
    { day: "Today", val: 28 }
  ];

  const maxVal = 40;
  const minVal = 10;
  const range = maxVal - minVal;
  const chartHeight = 130;
  const gap = 48;

  const coordinates = points.map((p, idx) => {
    const x = 35 + idx * gap;
    const y = 160 - ((p.val - minVal) / range) * chartHeight;
    return { x, y, ...p };
  });

  const pathD = coordinates.reduce((acc, curr, idx) => {
    return idx === 0 ? `M ${curr.x} ${curr.y}` : `${acc} L ${curr.x} ${curr.y}`;
  }, "");

  const dots = coordinates.map((c) => {
    const isWarning = c.val > 24;
    const dotFill = isWarning ? "var(--accent-amber)" : "var(--accent-blue)";
    return `
      <circle cx="${c.x}" cy="${c.y}" r="5" fill="${dotFill}" stroke="var(--bg-card)" stroke-width="2" />
      <text x="${c.x}" y="${c.y - 10}" font-family="var(--font-mono)" font-size="10" fill="var(--text-main)" text-anchor="middle">${c.val}h</text>
      <text x="${c.x}" y="180" font-family="var(--font-mono)" font-size="11" fill="var(--text-muted)" text-anchor="middle">${c.day}</text>
    `;
  }).join("");

  return `
    <svg class="svg-chart" viewBox="0 0 380 200" preserveAspectRatio="xMidYMid meet">
      <line x1="30" y1="160" x2="360" y2="160" stroke="var(--border)" stroke-width="1" />
      <line x1="30" y1="95" x2="360" y2="95" stroke="var(--border-subtle)" stroke-dasharray="3,3" />
      <line x1="30" y1="30" x2="360" y2="30" stroke="var(--border-subtle)" stroke-dasharray="3,3" />
      <path d="${pathD}" fill="none" stroke="var(--accent-amber)" stroke-width="2.5" />
      ${dots}
    </svg>
  `;
}

/* ============================================================================
   9. SCREEN 4: TEAM ROSTER PAGE (EASY TO UNDERSTAND & MINIMALIST)
   Card Layout Directly Inspired by Image 1's Order Cards!
   ============================================================================ */
function renderTeamScreen(container) {
  const scope = STATE.selectedScope;
  const devsToShow = MOCK_DATA.developers.filter(d => isDevActiveInRepo(d.name, scope));

  container.innerHTML = `
    <div style="margin-bottom:1.25rem; display:flex; justify-content:space-between; align-items:center; flex-wrap:wrap; gap:1rem;">
      <div>
        <h2 style="font-size:1.25rem; font-weight:600; letter-spacing:-0.02em;">Team Roster</h2>
        <p class="muted" style="font-size:0.8rem;">
          ${scope === 'all' ? '10 engineers · Membership derived dynamically from repository activity' : `Engineers active in ${scope}`}
        </p>
      </div>
      <div style="display:flex; align-items:center; gap:0.5rem;">
        <span class="mono muted" style="font-size:0.74rem;">${devsToShow.length} of 10 engineers</span>
      </div>
    </div>

    <!-- Team Cards Grid -->
    <div class="team-grid">
      ${devsToShow.map(dev => {
        const devRepos = getDevRepos(dev.name);
        const isQuiet = dev.inactivityDays >= 3;
        const workloadColor = dev.workload === "overloaded" ? "var(--accent-red)" : (dev.workload === "normal" ? "var(--accent-green)" : "var(--text-muted)");

        const scopedDevPrs = MOCK_DATA.pullRequests.filter(p => p.authorId === dev.id && (scope === 'all' || p.repo === scope));
        const scopedDevTasks = MOCK_DATA.tasks.filter(t => t.assigneeId === dev.id && (scope === 'all' || t.repo === scope));

        const donePr = scopedDevPrs.find(p => p.state === "Merged");
        const nextPr = scopedDevPrs.find(p => p.state !== "Merged");
        const nextTask = scopedDevTasks.find(t => t.status !== "Done");

        const doneLine = donePr
          ? `Merged #${donePr.number} (${donePr.title})`
          : (isQuiet ? "No GitHub activity (3d)" : dev.lastActivity);
        const nextLine = nextPr
          ? `${nextPr.state}: #${nextPr.number} (${nextPr.title})`
          : (nextTask ? `${nextTask.key}: ${nextTask.title}` : "No open queue");

        return `
          <div class="team-card-modern" data-rc-action="nav" data-rc-hash="#/developer?dev=${encodeURIComponent(dev.name)}">
            <div>
              <div class="team-card-top-row">
                <div class="team-member-profile">
                  <div class="avatar-md">
                    ${dev.initials}
                    <div class="avatar-status-badge" style="background:${isQuiet ? 'var(--accent-amber)' : 'var(--accent-green)'};"></div>
                  </div>
                  <div>
                    <div style="font-weight:600; font-size:0.94rem; letter-spacing:-0.01em;">${dev.name}</div>
                    <div class="muted" style="font-size:0.74rem;">${dev.role}</div>
                  </div>
                </div>
                <div style="display:flex; align-items:center; gap:0.5rem;">
                  <span class="pill ${isQuiet ? 'pill-warning' : 'pill-neutral'}">
                    <span class="dot ${isQuiet ? 'dot-amber' : 'dot-green'}"></span>
                    ${isQuiet ? '3d quiet' : 'Active'}
                  </span>
                  <span class="team-card-arrow" title="Open profile">↗</span>
                </div>
              </div>

              <!-- Associated Repos Ghost Tags -->
              <div class="team-repos-bar">
                ${devRepos.map(r => getRepoTagHtml(r)).join(' ')}
                ${devRepos.length > 1 ? '<span class="pill pill-neutral" style="font-size:0.65rem;">Cross-repo</span>' : ''}
              </div>

              <!-- 3 Column Quick Stats Box -->
              <div class="team-stats-grid">
                <div class="team-stat-item">
                  <span class="team-stat-val">${scopedDevPrs.length}</span>
                  <span class="team-stat-lbl">Open PRs</span>
                </div>
                <div class="team-stat-item">
                  <span class="team-stat-val">${scopedDevTasks.length}</span>
                  <span class="team-stat-lbl">Tasks</span>
                </div>
                <div class="team-stat-item">
                  <span class="team-stat-val">${dev.name === 'Aarav Mehta' ? 3 : 2}</span>
                  <span class="team-stat-lbl">Meetings</span>
                </div>
              </div>

              <!-- Compact 2-line Standup Status -->
              <div class="team-standup-snippet">
                <div class="team-standup-line">
                  <span class="team-standup-key">Done:</span>
                  <span class="${isQuiet && !donePr ? 'text-warning' : ''}" style="overflow:hidden; text-overflow:ellipsis;">${doneLine}</span>
                </div>
                <div class="team-standup-line">
                  <span class="team-standup-key">Next:</span>
                  <span style="overflow:hidden; text-overflow:ellipsis;">${nextLine}</span>
                </div>
              </div>

              <!-- Workload Progress -->
              <div class="workload-meter">
                <div class="workload-header">
                  <span class="muted">Sprint load</span>
                  <span class="mono" style="font-weight:500; text-transform:capitalize;">${dev.workload} (${dev.workloadPct}%)</span>
                </div>
                <div class="workload-bar-track">
                  <div class="workload-bar-fill" style="width:${dev.workloadPct}%; background:${workloadColor};"></div>
                </div>
              </div>
            </div>
          </div>
        `;
      }).join("")}
    </div>
  `;
}

/* ============================================================================
   10. SCREEN 5: DEVELOPER PROFILE (HERO CARD INSPIRED BY IMAGE 2)
   ============================================================================ */
function renderDeveloperProfileScreen(container, devName) {
  const dev = MOCK_DATA.developers.find(d => d.name === devName) || MOCK_DATA.developers[0];
  const devRepos = getDevRepos(dev.name);
  const filterRepo = STATE.profileRepoFilter || "all";

  const devPrs = MOCK_DATA.pullRequests.filter(pr => pr.authorId === dev.id && (filterRepo === "all" || pr.repo === filterRepo));
  const devCommits = MOCK_DATA.commits.filter(c => c.author === dev.name && (filterRepo === "all" || c.repo === filterRepo));
  const devTasks = MOCK_DATA.tasks.filter(t => t.assigneeId === dev.id && (filterRepo === "all" || t.repo === filterRepo));
  const devMeetings = MOCK_DATA.meetings.filter(m => m.attendeeNames.includes(dev.name));

  const reviewsConducted = MOCK_DATA.pullRequests.filter(pr => 
    pr.author !== dev.name &&
    pr.reviewers && 
    pr.reviewers.some(r => r.name === dev.name) &&
    (filterRepo === "all" || pr.repo === filterRepo)
  );

  container.innerHTML = `
    <!-- Hero Profile Card (Inspired by Image 2 Mobile Profile Header!) -->
    <div class="dev-profile-hero">
      <div class="profile-meta-wrap">
        <div class="avatar-halo-ring">
          <div class="avatar-lg">
            ${dev.initials}
          </div>
        </div>
        <div>
          <div style="display:flex; align-items:center; gap:0.75rem;">
            <h1 style="font-size:1.35rem; font-weight:600; letter-spacing:-0.02em;">${dev.name}</h1>
            <span class="pill ${dev.inactivityDays >= 3 ? 'pill-warning' : 'pill-neutral'}">
              <span class="dot ${dev.inactivityDays >= 3 ? 'dot-amber' : 'dot-green'}"></span>
              ${dev.inactivityDays >= 3 ? 'No GitHub activity for 3 days' : 'Active today'}
            </span>
          </div>
          <p class="muted" style="font-size:0.82rem; margin-top:0.25rem;">${dev.role} · @${dev.github} · ${dev.email}</p>
          
          <div style="display:flex; align-items:center; gap:0.5rem; margin-top:0.65rem;">
            <span class="mono muted" style="font-size:0.72rem;">Repos:</span>
            ${devRepos.map(r => getRepoTagHtml(r)).join(' ')}
          </div>
        </div>
      </div>

      <div style="display:flex; align-items:center; gap:1.25rem; flex-wrap:wrap;">
        <div class="profile-hero-stats">
          <div class="hero-stat-box">
            <span class="hero-stat-val tabular-nums">${devPrs.length}</span>
            <span class="hero-stat-lbl" style="text-transform:none; font-size:11px;">Open PRs</span>
          </div>
          <div style="width:1px; height:28px; background:var(--border);"></div>
          <div class="hero-stat-box">
            <span class="hero-stat-val tabular-nums">${devTasks.length}</span>
            <span class="hero-stat-lbl" style="text-transform:none; font-size:11px;">Tasks</span>
          </div>
          <div style="width:1px; height:28px; background:var(--border);"></div>
          <div class="hero-stat-box">
            <span class="hero-stat-val tabular-nums">${dev.workloadPct}%</span>
            <span class="hero-stat-lbl" style="text-transform:none; font-size:11px;">Load</span>
          </div>
        </div>

        <button class="btn btn-primary" data-rc-action="open-report-modal" data-rc-arg="${dev.name}">
          Generate Sitrep
        </button>
      </div>
    </div>

    <!-- Tabs Header with Local Repo Dropdown -->
    <div class="profile-tabs-header">
      <div class="profile-tabs-nav" id="profile-tabs">
        <button class="tab-btn active" data-rc-action="profile-tab" data-rc-arg="activity">Activity Timeline (${devCommits.length + reviewsConducted.length})</button>
        <button class="tab-btn" data-rc-action="profile-tab" data-rc-arg="prs">Pull Requests (${devPrs.length})</button>
        <button class="tab-btn" data-rc-action="profile-tab" data-rc-arg="tasks">Jira Tasks (${devTasks.length})</button>
        <button class="tab-btn" data-rc-action="profile-tab" data-rc-arg="meetings">Meetings (${devMeetings.length})</button>
      </div>

      <div style="display:flex; align-items:center; gap:0.5rem;">
        <span class="mono muted" style="font-size:0.72rem;">Filter Tabs:</span>
        ${buildRcDropdown({
          id: "profile-repo-filter",
          selected: filterRepo,
          alignRight: true,
          items: [
            { value: "all", label: "All repos" },
            { value: "acme/api-server", label: "acme/api-server" },
            { value: "acme/web-app", label: "acme/web-app" }
          ],
          onchange: `changeProfileRepoFilter(${JSON.stringify(dev.name)}, VALUE)`
        })}
      </div>
    </div>

    <!-- Tab 1: Activity Timeline -->
    <div id="tab-content-activity" class="profile-tab-pane">
      <div class="timeline">
        ${reviewsConducted.map(pr => `
          <div class="timeline-item">
            <div class="timeline-dot dot-review"></div>
            <div class="timeline-content">
              <div class="timeline-meta">
                <div style="display:flex; align-items:center; gap:0.4rem;">
                  <span class="flag-badge" style="background:var(--accent-purple-bg); color:var(--accent-purple); border:1px solid rgba(188,140,255,0.4);">REVIEWED</span>
                  ${getRepoTagHtml(pr.repo)}
                </div>
                <span class="mono muted">Yesterday</span>
              </div>
              <div style="font-size:0.86rem; font-weight:700; margin-bottom:0.35rem;">
                Reviewed PR #${pr.number} "${pr.title}" (Author: ${pr.author})
              </div>
              <p class="muted" style="font-size:0.78rem;">
                Conducted architectural review and validated WebSocket backpressure mechanics.
              </p>
              <div style="margin-top:0.5rem;">
                <button class="btn-pill-action" data-rc-action="open-pr" data-rc-arg="${pr.id}">Inspect PR #${pr.number} ↗</button>
              </div>
            </div>
          </div>
        `).join("")}

        ${devCommits.map(c => `
          <div class="timeline-item">
            <div class="timeline-dot"></div>
            <div class="timeline-content">
              <div class="timeline-meta">
                <div style="display:flex; align-items:center; gap:0.4rem;">
                  <span class="mono" style="font-weight:700; color:var(--accent-blue);">${c.hash}</span>
                  ${getRepoTagHtml(c.repo)}
                </div>
                <span class="mono muted">${c.time}</span>
              </div>
              <div style="font-size:0.86rem; font-weight:600; margin-bottom:0.35rem;">${c.message}</div>
              <div style="display:flex; justify-content:space-between; align-items:center;">
                <span class="pr-size-tag mono">${c.lines}</span>
                ${c.linkedPr ? `<button class="evidence-link" data-rc-action="open-pr" data-rc-arg="${c.linkedPr}">Linked PR #${c.linkedPr} ↗</button>` : ''}
              </div>
            </div>
          </div>
        `).join("")}
      </div>
    </div>

    <!-- Tab 2: Pull Requests Table -->
    <div id="tab-content-prs" class="profile-tab-pane" style="display:none;">
      <div class="data-table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th>PR & Title</th>
              <th>Repo</th>
              <th>State</th>
              <th>Size</th>
              <th>CI</th>
              <th>Review Status</th>
              <th>Age</th>
            </tr>
          </thead>
          <tbody>
            ${devPrs.map(pr => `
              <tr class="clickable-row" data-rc-action="open-pr" data-rc-arg="${pr.id}">
                <td>
                  <span class="mono" style="font-weight:700; color:var(--accent-blue);">#${pr.number}</span>
                  <span style="font-weight:600; margin-left:0.5rem;">${pr.title}</span>
                </td>
                <td>${getRepoTagHtml(pr.repo)}</td>
                <td><span class="pill ${getPrStatePillClass(pr.state)}">${pr.state}</span></td>
                <td class="pr-size-tag mono"><span class="pr-add">+${pr.additions}</span> / <span class="pr-del">-${pr.deletions}</span></td>
                <td><span class="pill ${pr.ciStatus === 'passing' ? 'pill-healthy' : 'pill-danger'}">${pr.ciStatus}</span></td>
                <td class="mono" style="font-size:0.75rem;">${pr.reviewStatus}</td>
                <td class="muted">${pr.ageFormatted}</td>
              </tr>
            `).join("")}
          </tbody>
        </table>
      </div>
    </div>

    <!-- Tab 3: Tasks -->
    <div id="tab-content-tasks" class="profile-tab-pane" style="display:none;">
      <div style="display:grid; grid-template-columns:repeat(auto-fill, minmax(300px, 1fr)); gap:1rem;">
        ${devTasks.map(t => `
          <div class="kanban-card" data-rc-action="open-task" data-rc-arg="${t.key}">
            <div class="kanban-card-top">
              <span class="mono" style="font-weight:700; color:var(--accent-blue);">${t.key}</span>
              ${getRepoTagHtml(t.repo)}
            </div>
            <div class="kanban-card-title">${t.title}</div>
            <div class="kanban-card-footer">
              <span class="priority-${t.priority.toLowerCase()}">${t.priority} Priority</span>
              <span class="mono muted">${t.dueDate}</span>
            </div>
          </div>
        `).join("")}
      </div>
    </div>

    <!-- Tab 4: Meetings -->
    <div id="tab-content-meetings" class="profile-tab-pane" style="display:none;">
      <div style="display:flex; flex-direction:column; gap:0.75rem;">
        ${devMeetings.map(m => `
          <div class="meeting-item-card">
            <div>
              <div style="font-weight:600; font-size:0.88rem;">${m.title}</div>
              <div class="muted mono" style="font-size:0.74rem;">${m.dayFormatted} • ${m.time}</div>
            </div>
            <a href="${m.link}" target="_blank" rel="noopener noreferrer" class="btn btn-sm btn-secondary">Join Call</a>
          </div>
        `).join("")}
      </div>
    </div>
  `;
}

function changeProfileRepoFilter(devName, repo) {
  STATE.profileRepoFilter = repo;
  renderDeveloperProfileScreen(document.getElementById("app-view"), devName);
}

function switchProfileTab(tabName) {
  const tabs = document.querySelectorAll("#profile-tabs .tab-btn");
  tabs.forEach(t => t.classList.remove("active"));
  event.target.classList.add("active");

  const panes = document.querySelectorAll(".profile-tab-pane");
  panes.forEach(p => p.style.display = "none");

  const targetPane = document.getElementById(`tab-content-${tabName}`);
  if (targetPane) targetPane.style.display = "block";
}

/* ============================================================================
   11. SCREEN 6: PULL REQUESTS PAGE
   ============================================================================ */
function renderPullRequestsScreen(container) {
  let prs = MOCK_DATA.pullRequests;

  if (STATE.selectedScope !== "all") {
    prs = prs.filter(pr => pr.repo === STATE.selectedScope);
  }

  if (STATE.currentRole === "developer") {
    prs = prs.filter(pr => pr.author === STATE.currentDev);
  }

  if (STATE.prFilters.state !== "all") {
    prs = prs.filter(pr => pr.state.toLowerCase() === STATE.prFilters.state.toLowerCase());
  }
  if (STATE.prFilters.author !== "all" && STATE.currentRole === "pm") {
    prs = prs.filter(pr => pr.author === STATE.prFilters.author);
  }
  if (STATE.prFilters.repo !== "all") {
    prs = prs.filter(pr => pr.repo === STATE.prFilters.repo);
  }
  if (STATE.prFilters.search) {
    const s = STATE.prFilters.search.toLowerCase();
    prs = prs.filter(pr => pr.title.toLowerCase().includes(s) || pr.number.toString().includes(s) || pr.branch.toLowerCase().includes(s));
  }

  container.innerHTML = `
    <div style="margin-bottom:1.5rem; display:flex; justify-content:space-between; align-items:center; flex-wrap:wrap; gap:1rem;">
      <div>
        <h2 style="font-size:1.35rem; font-weight:800; letter-spacing:-0.02em;">Pull Requests Telemetry</h2>
        <p class="muted" style="font-size:0.82rem;">Review states, CI checks, diff line counters, and automated size/staleness flags.</p>
      </div>
      <div style="display:flex; align-items:center; gap:0.75rem; flex-wrap:wrap;">
        <!-- Card View vs Table View Toggle (Inspired by Image 1) -->
        <div class="view-switch-control">
          <button class="view-switch-btn ${STATE.prViewMode === 'card' ? 'active' : ''}" data-rc-action="pr-view" data-rc-arg="card">
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="3" width="7" height="7"></rect><rect x="14" y="3" width="7" height="7"></rect><rect x="14" y="14" width="7" height="7"></rect><rect x="3" y="14" width="7" height="7"></rect></svg>
            Card view
          </button>
          <button class="view-switch-btn ${STATE.prViewMode === 'table' ? 'active' : ''}" data-rc-action="pr-view" data-rc-arg="table">
            <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><line x1="8" y1="6" x2="21" y2="6"></line><line x1="8" y1="12" x2="21" y2="12"></line><line x1="8" y1="18" x2="21" y2="18"></line><line x1="3" y1="6" x2="3.01" y2="6"></line><line x1="3" y1="12" x2="3.01" y2="12"></line><line x1="3" y1="18" x2="3.01" y2="18"></line></svg>
            Table view
          </button>
        </div>

        <div style="display:flex; gap:0.5rem;">
          <span class="pill pill-danger">1 Failing CI</span>
          <span class="pill pill-warning">2 Stale Reviews</span>
          <span class="pill" style="background:var(--accent-purple-bg); color:var(--accent-purple); border:1px solid var(--accent-purple-border);">1 Large PR</span>
        </div>
      </div>
    </div>

    <!-- Filter Bar -->
    <div class="table-filter-bar">
      <div class="filter-group">
        <input type="text" class="form-control" placeholder="Search title, #ID, or branch..." value="${STATE.prFilters.search}" data-rc-input="pr-search" style="width:240px; border-radius:var(--radius-pill);">
        
        ${buildRcDropdown({
          id: "pr-filter-repo",
          selected: STATE.prFilters.repo,
          items: [
            { value: "all", label: "All Repos (Table)" },
            { value: "acme/api-server", label: "acme/api-server" },
            { value: "acme/web-app", label: "acme/web-app" }
          ],
          onchange: "applyPrFilter('repo', VALUE)"
        })}

        ${buildRcDropdown({
          id: "pr-filter-state",
          selected: STATE.prFilters.state,
          items: [
            { value: "all", label: "All States" },
            { value: "open", label: "Open" },
            { value: "in review", label: "In Review" },
            { value: "approved", label: "Approved" },
            { value: "changes requested", label: "Changes Requested" },
            { value: "draft", label: "Draft" },
            { value: "merged", label: "Merged" }
          ],
          onchange: "applyPrFilter('state', VALUE)"
        })}

        ${STATE.currentRole === 'pm' ? buildRcDropdown({
          id: "pr-filter-author",
          selected: STATE.prFilters.author,
          items: [
            { value: "all", label: "All Authors" },
            ...MOCK_DATA.developers.map(d => ({ value: d.name, label: d.name }))
          ],
          onchange: "applyPrFilter('author', VALUE)"
        }) : ''}
      </div>

      <div class="mono muted" style="font-size:0.75rem;">Showing ${prs.length} pull requests</div>
    </div>

    ${STATE.prViewMode === 'card' ? `
      <!-- Card Grid View (Directly Styled Like Image 1) -->
      <div class="pr-card-grid">
        ${prs.map(pr => {
          const dev = MOCK_DATA.developers.find(d => d.name === pr.author);
          const isStale = pr.ageDays >= 4 && pr.state !== "Merged";
          const isLarge = (pr.additions + pr.deletions) > 800;
          const isFailing = pr.ciStatus === "failing";

          return `
            <div class="pr-card-modern" data-rc-action="open-pr" data-rc-arg="${pr.id}">
              <div>
                <div class="pr-card-top">
                  <div class="pr-author-wrap">
                    <div class="avatar-sm" style="background:${dev ? dev.avatarColor : '#444'}; color:#FFF;">
                      ${dev ? dev.initials : 'DV'}
                    </div>
                    <div>
                      <div style="font-weight:700; font-size:0.95rem;">${pr.author}</div>
                      <div class="mono text-blue" style="font-size:0.74rem; font-weight:700;">#${pr.number} • ${pr.branch}</div>
                    </div>
                  </div>
                  <span class="pill ${getPrStatePillClass(pr.state)}">${pr.state}</span>
                </div>

                <div class="pr-card-title">${pr.title}</div>

                <div class="pr-card-meta-row">
                  <div>
                    <div class="pr-meta-label">Repository</div>
                    <div class="pr-meta-value">${getRepoTagHtml(pr.repo)}</div>
                  </div>
                  <div>
                    <div class="pr-meta-label">Diff Lines</div>
                    <div class="pr-meta-value mono"><span class="text-healthy">+${pr.additions}</span> / <span class="text-danger">-${pr.deletions}</span></div>
                  </div>
                  <div>
                    <div class="pr-meta-label">CI Status</div>
                    <div class="pr-meta-value">
                      <span class="pill ${pr.ciStatus === 'passing' ? 'pill-healthy' : 'pill-danger'}" style="font-size:0.65rem;">${pr.ciStatus}</span>
                    </div>
                  </div>
                  <div>
                    <div class="pr-meta-label">Age</div>
                    <div class="pr-meta-value mono muted">${pr.ageFormatted}</div>
                  </div>
                </div>

                ${pr.linkedTask ? `
                  <div style="font-size:0.76rem; margin-bottom:0.75rem; display:flex; align-items:center; gap:0.4rem;">
                    <span class="muted">Linked Task:</span>
                    <span class="mono text-blue font-bold">${pr.linkedTask}</span>
                  </div>
                ` : ''}

                <div style="display:flex; gap:0.35rem; flex-wrap:wrap; margin-bottom:1.1rem;">
                  ${isFailing ? '<span class="flag-badge flag-failing">FAILING CI</span>' : ''}
                  ${isStale ? '<span class="flag-badge flag-stale">STALE (4d)</span>' : ''}
                  ${isLarge ? '<span class="flag-badge flag-large">LARGE (1.8K)</span>' : ''}
                  ${pr.problemType === 'CROSS_REPO_REVIEW' ? '<span class="pill pill-info" style="font-size:0.62rem;">CROSS-REPO REVIEW</span>' : ''}
                </div>
              </div>

              <!-- Prominent Dark Action Pill Button (Image 1 "Order details ↗" style) -->
              <button class="btn-pill-action" data-rc-action="open-pr" data-rc-arg="${pr.id}" data-rc-stop="1">
                Review PR #${pr.number} ↗
              </button>
            </div>
          `;
        }).join("")}
      </div>
    ` : `
      <!-- Table View -->
      <div class="data-table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th>PR & Title</th>
              <th>Repository</th>
              <th>Author</th>
              <th>State</th>
              <th>Size (+/-)</th>
              <th>CI</th>
              <th>Review Status</th>
              <th>Age</th>
              <th>Linked Task</th>
              <th>Flags</th>
            </tr>
          </thead>
          <tbody>
            ${prs.map(pr => {
              const isStale = pr.ageDays >= 4 && pr.state !== "Merged";
              const isLarge = (pr.additions + pr.deletions) > 800;
              const isFailing = pr.ciStatus === "failing";

              return `
                <tr class="clickable-row" data-rc-action="open-pr" data-rc-arg="${pr.id}">
                  <td>
                    <div style="display:flex; align-items:center; gap:0.5rem;">
                      <span class="mono" style="font-weight:700; color:var(--accent-blue);">#${pr.number}</span>
                      <span style="font-weight:600;">${pr.title}</span>
                    </div>
                    <div class="mono muted" style="font-size:0.7rem; margin-top:0.2rem;">${pr.branch}</div>
                  </td>
                  <td>${getRepoTagHtml(pr.repo)}</td>
                  <td><span style="font-weight:600;">${pr.author}</span></td>
                  <td><span class="pill ${getPrStatePillClass(pr.state)}">${pr.state}</span></td>
                  <td class="pr-size-tag mono">
                    <span class="pr-add">+${pr.additions}</span> / <span class="pr-del">-${pr.deletions}</span>
                  </td>
                  <td>
                    <span class="pill ${pr.ciStatus === 'passing' ? 'pill-healthy' : 'pill-danger'}">
                      ${pr.ciStatus}
                    </span>
                  </td>
                  <td class="mono" style="font-size:0.75rem;">${pr.reviewStatus}</td>
                  <td class="muted">${pr.ageFormatted}</td>
                  <td>
                    ${pr.linkedTask ? `<span class="mono text-blue font-bold">${pr.linkedTask}</span>` : '<span class="muted">—</span>'}
                  </td>
                  <td>
                    <div style="display:flex; gap:0.3rem; flex-wrap:wrap;">
                      ${isFailing ? '<span class="flag-badge flag-failing">FAILING CI</span>' : ''}
                      ${isStale ? '<span class="flag-badge flag-stale">STALE</span>' : ''}
                      ${isLarge ? '<span class="flag-badge flag-large">LARGE (1.8K)</span>' : ''}
                    </div>
                  </td>
                </tr>
              `;
            }).join("")}
          </tbody>
        </table>
      </div>
    `}
  `;
}

function togglePrView(mode) {
  STATE.prViewMode = mode;
  renderPullRequestsScreen(document.getElementById("app-view"));
}

function applyPrFilter(key, val) {
  STATE.prFilters[key] = val;
  renderPullRequestsScreen(document.getElementById("app-view"));
}

function getPrStatePillClass(state) {
  switch (state.toLowerCase()) {
    case "merged": return "pill-healthy";
    case "approved": return "pill-healthy";
    case "in review": return "pill-warning";
    case "changes requested": return "pill-danger";
    case "open": return "pill-info";
    case "draft": return "pill-neutral";
    default: return "pill-neutral";
  }
}

/* ============================================================================
   12. SCREEN 7: TASKS BOARD
   ============================================================================ */
function renderTasksBoardScreen(container) {
  const columns = ["To Do", "In Progress", "In Review", "Done", "Declined"];
  let tasks = filterByGlobalScope(MOCK_DATA.tasks);

  if (STATE.currentRole === "developer") {
    tasks = tasks.filter(t => t.assignee === STATE.currentDev);
  }

  container.innerHTML = `
    <div style="margin-bottom:1.5rem; display:flex; justify-content:space-between; align-items:center; flex-wrap:wrap; gap:1rem;">
      <div>
        <h2 style="font-size:1.35rem; font-weight:800; letter-spacing:-0.02em;">Jira Tasks & Alignment Board</h2>
        <p class="muted" style="font-size:0.82rem;">Every task carries repository context and checks for status mismatches against Git reality.</p>
      </div>
      <div style="display:flex; gap:0.5rem;">
        <span class="mismatch-badge" data-tooltip="Done in Jira but PR is still open in GitHub">⚠️ 1 Git/Jira Mismatch</span>
        <span class="pill pill-danger">1 Overdue Task</span>
      </div>
    </div>

    <div class="kanban-board">
      ${columns.map(col => {
        const colTasks = tasks.filter(t => t.status.toLowerCase() === col.toLowerCase());
        return `
          <div class="kanban-col">
            <div class="kanban-col-header">
              <span class="kanban-col-title">${col}</span>
              <span class="kanban-count-pill">${colTasks.length}</span>
            </div>
            <div class="kanban-cards">
              ${colTasks.map(t => {
                const linkedPr = t.linkedPrId ? MOCK_DATA.pullRequests.find(p => p.id === t.linkedPrId) : null;
                const dev = MOCK_DATA.developers.find(d => d.name === t.assignee);

                return `
                  <div class="kanban-card" data-rc-action="open-task" data-rc-arg="${t.key}">
                    <div class="kanban-card-top">
                      <span class="mono" style="font-weight:700; color:var(--accent-blue);">${t.key}</span>
                      ${getRepoTagHtml(t.repo)}
                    </div>

                    <div class="kanban-card-title">${t.title}</div>

                    ${t.isMismatch ? `
                      <div style="margin-bottom:0.6rem;">
                        <span class="mismatch-badge" data-tooltip="${t.mismatchReason}">
                          MISMATCH: PR #145 STILL OPEN
                        </span>
                      </div>
                    ` : ''}

                    ${t.isOverdue ? `
                      <div style="margin-bottom:0.6rem;">
                        <span class="flag-badge flag-failing">OVERDUE (1 DAY)</span>
                      </div>
                    ` : ''}

                    ${linkedPr ? `
                      <div style="margin-bottom:0.6rem; font-size:0.72rem;">
                        <span class="evidence-link" data-rc-action="open-pr" data-rc-arg="${linkedPr.id}" data-rc-stop="1">
                          PR #${linkedPr.number} • ${linkedPr.state} ↗
                        </span>
                      </div>
                    ` : ''}

                    <div class="kanban-card-footer">
                      <div style="display:flex; align-items:center; gap:0.4rem;">
                        <div class="avatar-sm" style="width:24px; height:24px; font-size:0.65rem; background:${dev ? dev.avatarColor : '#333'}; color:#FFF;">
                          ${dev ? dev.initials : 'UN'}
                        </div>
                        <span class="muted">${t.assignee.split(' ')[0]}</span>
                      </div>
                      <span class="mono ${t.isOverdue ? 'text-danger' : 'muted'}">${t.dueDate}</span>
                    </div>
                  </div>
                `;
              }).join("")}
            </div>
          </div>
        `;
      }).join("")}
    </div>
  `;
}

/* ============================================================================
   13. SCREEN 8: CALENDAR / MY DAY
   ============================================================================ */
function renderCalendarScreen(container) {
  const isPm = STATE.currentRole === "pm";
  const activeDev = STATE.currentDev;
  const scope = STATE.selectedScope;

  let meetings = MOCK_DATA.meetings;
  if (!isPm) {
    meetings = meetings.filter(m => m.attendeeNames.includes(activeDev));
  }

  const activeDevsForStrip = MOCK_DATA.developers.filter(d => isDevActiveInRepo(d.name, scope));

  const myTasks = MOCK_DATA.tasks.filter(t => t.assignee === (isPm ? "Aarav Mehta" : activeDev) && t.status !== "Done" && t.status !== "Declined");
  const myPrs = MOCK_DATA.pullRequests.filter(p => p.author === (isPm ? "Aarav Mehta" : activeDev) && p.state !== "Merged");

  container.innerHTML = `
    <div style="margin-bottom:1.5rem; display:flex; justify-content:space-between; align-items:center;">
      <div>
        <h2 style="font-size:1.35rem; font-weight:800; letter-spacing:-0.02em;">${isPm ? 'Platform & App Availability Strip' : 'My Day & Calendar'}</h2>
        <p class="muted" style="font-size:0.82rem;">Meetings from Google Calendar and sprint work unified in one view.</p>
      </div>
      <span class="mono muted" style="font-size:0.75rem;">Timezone: UTC</span>
    </div>

    ${isPm ? `
      <div class="card availability-strip-card">
        <div class="card-header">
          <h3 class="card-title">Team Meeting Density Strip (Today: 09:00 - 18:00 UTC)</h3>
          <span class="pill pill-info">${scope === 'all' ? 'All Repos' : scope}</span>
        </div>
        <p class="muted" style="font-size:0.75rem;">Identify overlapping focus blocks and meeting congestion.</p>

        <div class="avail-timeline-grid">
          ${activeDevsForStrip.map(dev => `
            <div class="avail-member-row">
              <div style="display:flex; align-items:center; gap:0.5rem;">
                <div class="avatar-sm" style="width:26px; height:26px; font-size:0.7rem; background:${dev.avatarColor}; color:#FFF;">${dev.initials}</div>
                <span style="font-size:0.82rem; font-weight:700;">${dev.name.split(' ')[0]}</span>
              </div>
              <div class="avail-hours-bar">
                <div class="avail-block-busy" style="grid-column: 1 / 2;" title="09:30 Stand-up"></div>
                ${dev.name === "Aarav Mehta" ? '<div class="avail-block-busy" style="grid-column: 6 / 7;" title="14:00 Mid-Sprint Check"></div><div class="avail-block-busy" style="grid-column: 8 / 9;" title="16:00 1:1 Sync"></div>' : ''}
                ${dev.name === "Priya Nair" ? '<div class="avail-block-busy" style="grid-column: 6 / 7;" title="14:00 Mid-Sprint Check"></div>' : ''}
                ${dev.name === "Sara Khan" ? '<div class="avail-block-busy" style="grid-column: 6 / 7;" title="14:00 Mid-Sprint Check"></div>' : ''}
                ${dev.name === "Rohan Das" ? '<div class="avail-block-busy" style="grid-column: 8 / 9;" title="16:00 1:1 Sync"></div>' : ''}
              </div>
            </div>
          `).join("")}
        </div>
      </div>
    ` : ''}

    <div class="calendar-layout">
      <div class="card">
        <div class="card-header">
          <h3 class="card-title">Agenda: Today & Tomorrow</h3>
          <span class="pill pill-neutral">${meetings.length} Meetings</span>
        </div>

        <div style="display:flex; flex-direction:column; gap:0.75rem;">
          ${meetings.map(m => `
            <div class="meeting-item-card">
              <div>
                <div style="display:flex; align-items:center; gap:0.5rem; margin-bottom:0.25rem;">
                  <span class="pill pill-info">${m.type}</span>
                  <span style="font-weight:700; font-size:0.9rem;">${m.title}</span>
                </div>
                <div class="mono muted" style="font-size:0.74rem;">${m.dayFormatted} • ${m.time}</div>
                <div style="display:flex; align-items:center; gap:0.35rem; margin-top:0.4rem;">
                  <span class="muted" style="font-size:0.7rem;">Attendees:</span>
                  ${m.attendees.map(a => `<span class="avatar-sm" style="width:22px; height:22px; font-size:0.65rem;">${a}</span>`).join('')}
                </div>
              </div>
              <a href="${m.link}" target="_blank" rel="noopener noreferrer" class="btn btn-sm btn-secondary" style="border-radius:var(--radius-pill);">
                Join Meet ↗
              </a>
            </div>
          `).join("")}
        </div>
      </div>

      <div class="card">
        <div class="card-header">
          <h3 class="card-title">My Work Today (${isPm ? 'Lead Context' : activeDev})</h3>
          <span class="pill pill-healthy">Live Telemetry</span>
        </div>

        <div style="margin-bottom:1.25rem;">
          <div class="mono muted" style="font-size:0.72rem; text-transform:uppercase; margin-bottom:0.5rem;">Assigned Tasks (${myTasks.length})</div>
          ${myTasks.length > 0 ? myTasks.map(t => `
            <div style="background:var(--bg-card-subtle); border:1px solid var(--border); border-radius:var(--radius-md); padding:0.75rem 0.95rem; margin-bottom:0.5rem; cursor:pointer;" data-rc-action="open-task" data-rc-arg="${t.key}">
              <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:0.2rem;">
                <span class="mono" style="font-weight:700; color:var(--accent-blue); font-size:0.78rem;">${t.key}</span>
                ${getRepoTagHtml(t.repo)}
              </div>
              <div style="font-size:0.84rem; font-weight:600;">${t.title}</div>
            </div>
          `).join("") : '<div class="muted" style="font-size:0.78rem;">No pending sprint tasks.</div>'}
        </div>

        <div>
          <div class="mono muted" style="font-size:0.72rem; text-transform:uppercase; margin-bottom:0.5rem;">Open Branches & PRs (${myPrs.length})</div>
          ${myPrs.length > 0 ? myPrs.map(p => `
            <div style="background:var(--bg-card-subtle); border:1px solid var(--border); border-radius:var(--radius-md); padding:0.75rem 0.95rem; margin-bottom:0.5rem; cursor:pointer;" data-rc-action="open-pr" data-rc-arg="${p.id}">
              <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:0.2rem;">
                <span class="mono" style="font-weight:700; color:var(--accent-blue); font-size:0.78rem;">#${p.number}</span>
                ${getRepoTagHtml(p.repo)}
              </div>
              <div style="font-size:0.84rem; font-weight:600;">${p.title}</div>
            </div>
          `).join("") : '<div class="muted" style="font-size:0.78rem;">No open PR branches.</div>'}
        </div>
      </div>
    </div>
  `;
}

/* ============================================================================
   14. SCREEN 9: UNIFIED REPORTS GENERATOR & ARCHIVE
   ============================================================================ */
function renderReportsScreen(container) {
  const activeRep = STATE.activeReport || generateReportContent({
    scope: "all",
    range: "today",
    targetPerson: "all"
  });

  container.innerHTML = `
    <div style="margin-bottom:1.5rem; display:flex; justify-content:space-between; align-items:center; flex-wrap:wrap; gap:1rem;">
      <div>
        <h2 style="font-size:1.35rem; font-weight:800; letter-spacing:-0.02em;">Sitrep Reports & Automated Digests</h2>
        <p class="muted" style="font-size:0.82rem;">Synthesized directly from GitHub pull requests, reviews, and Jira issue signals.</p>
      </div>
      <button class="btn btn-primary" data-rc-action="open-report-modal">Compose Custom Sitrep</button>
    </div>

    <!-- Quick Report History Chips -->
    <div style="margin-bottom:1.5rem;">
      <span class="mono muted" style="font-size:0.72rem; text-transform:uppercase;">Recent Generated Sitreps (Instant Reopen):</span>
      <div class="report-history-chips">
        ${MOCK_DATA.generatedReportHistory.map(h => `
          <button class="history-chip" data-rc-action="reopen-report" data-rc-arg="${h.id}">
            <span>📄</span>
            <strong>${h.title}</strong>
            <span class="mono muted">(${h.createdAt})</span>
          </button>
        `).join("")}
      </div>
    </div>

    <div class="reports-layout">
      <div style="display:flex; flex-direction:column; gap:1.5rem;">
        <div class="card" id="active-report-container">
          ${renderGeneratedReportHtml(activeRep)}
        </div>

        <div class="card">
          <div class="card-header">
            <div>
              <h3 class="card-title">Weekly Digest — Platform Team (Nov 15 - Nov 22)</h3>
              <span class="mono muted" style="font-size:0.72rem;">Aggregated Telemetry</span>
            </div>
            <span class="pill pill-healthy">Verified Shipped</span>
          </div>

          <div style="margin-bottom:1rem;">
            <div class="cat-heading cat-done">🚀 SHIPPED THIS WEEK</div>
            <ul style="padding-left:1.2rem; font-size:0.82rem; line-height:1.5;">
              <li>PR #135 GraphQL schema query complexity limiter merged to main by Aarav Mehta</li>
              <li>PR #136 Responsive mobile navigation drawer merged to main by Priya Nair</li>
              <li>PR #150 Dark mode tokens approved across UI kit</li>
            </ul>
          </div>

          <div style="margin-bottom:1rem;">
            <div class="cat-heading cat-pending">⚠️ SLIPPED / BLOCKED</div>
            <ul style="padding-left:1.2rem; font-size:0.82rem; line-height:1.5;">
              <li>PR #142 (acme/api-server) waiting 4 days for review response</li>
              <li>PR #152 (acme/web-app) waiting 4 days for review response</li>
              <li>Task ACM-201 WebSocket client memory leak investigation is 1 day overdue</li>
            </ul>
          </div>

          <div>
            <div class="cat-heading" style="color:var(--accent-red);">🔴 AT RISK (ACTION REQUIRED)</div>
            <ul style="padding-left:1.2rem; font-size:0.82rem; line-height:1.5;">
              <li>Task ACM-204 marked Done in Jira while PR #145 remains Open with unresolved comments</li>
              <li>PR #155 (acme/web-app) is 1,820 lines, risking severe review bottleneck</li>
              <li>Rohan Das has had no GitHub activity for 3 days</li>
            </ul>
          </div>
        </div>
      </div>

      <div style="display:flex; flex-direction:column; gap:1.5rem;">
        <div class="card">
          <div class="card-header">
            <h3 class="card-title">Delivery Channels</h3>
            <span class="pill pill-healthy">Automated 09:30 UTC</span>
          </div>

          <div style="display:flex; flex-direction:column; gap:0.75rem;">
            <label style="display:flex; align-items:center; justify-content:space-between; font-size:0.85rem; cursor:pointer;">
              <span>In-App Dashboard Banner</span>
              <input type="checkbox" checked data-rc-change="toggle-channel" data-rc-arg="dashboard">
            </label>
            <label style="display:flex; align-items:center; justify-content:space-between; font-size:0.85rem; cursor:pointer;">
              <span>Daily Executive Email</span>
              <input type="checkbox" checked data-rc-change="toggle-channel" data-rc-arg="email">
            </label>
            <label style="display:flex; align-items:center; justify-content:space-between; font-size:0.85rem; cursor:pointer;">
              <span>Slack Broadcast (<strong>#platform-sitrep</strong>)</span>
              <input type="checkbox" checked data-rc-change="toggle-channel" data-rc-arg="slack">
            </label>
          </div>
        </div>

        <div class="card">
          <div class="card-header">
            <h3 class="card-title">Slack Message Preview</h3>
            <span class="pill pill-neutral">Slack Block Kit</span>
          </div>

          <div class="slack-preview-card">
            <div class="slack-msg-header">
              <div class="slack-bot-icon">RC</div>
              <div>
                <span class="slack-bot-name">RollCall Sitrep</span>
                <span class="slack-app-badge">APP</span>
                <span class="muted" style="font-size:0.7rem; margin-left:0.35rem;">09:30 AM</span>
              </div>
            </div>

            <div class="slack-msg-body">
              <p><strong>Platform & Core Daily Sitrep • Thursday, Nov 22</strong></p>
              <p style="margin-top:0.35rem;">Good morning team! Multi-repo activity snapshot across 2 repos:</p>

              <div class="slack-callout-strip">
                <p><strong>✅ Shipped:</strong> PR #135 in api-server (Aarav), PR #136 in web-app (Priya)</p>
                <p><strong>⏳ Stale Reviews:</strong> PR #142 (api: 4d), PR #152 (web: 4d)</p>
                <p><strong>⚠️ CI Blocked:</strong> PR #143 in api-server (Arjun)</p>
                <p><strong>🔴 Jira Alert:</strong> ACM-204 marked Done, but PR #145 still Open in web-app</p>
              </div>

              <div style="display:flex; gap:0.5rem; margin-top:0.75rem;">
                <button class="btn btn-sm btn-secondary" data-rc-action="nav" data-rc-hash="#/dashboard">Open RollCall</button>
                <button class="btn btn-sm btn-secondary" data-rc-action="open-pr" data-rc-arg="142">Review PR #142</button>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>
  `;
}

function generateReportContent(params) {
  const { scope, range, targetPerson } = params;
  const isPersonReport = targetPerson && targetPerson !== "all";
  const isRepoReport = !isPersonReport && scope !== "all";
  const isTeamReport = !isPersonReport && scope === "all";

  let reportType = "team";
  if (isPersonReport) reportType = "person";
  else if (isRepoReport) reportType = "repo";

  const activePrs = MOCK_DATA.pullRequests.filter(pr => {
    if (scope !== "all" && pr.repo !== scope) return false;
    if (isPersonReport && pr.author !== targetPerson && !(pr.reviewers && pr.reviewers.some(r => r.name === targetPerson))) return false;
    
    if (range === "today") {
      return pr.ageDays === 0 || pr.mergedToday || pr.ageDays === 1;
    } else if (range === "yesterday") {
      return pr.ageDays === 1 || pr.ageDays === 2;
    }
    return true;
  });

  const openedCount = activePrs.filter(p => p.state !== "Merged").length;
  const mergedCount = activePrs.filter(p => p.state === "Merged").length;
  const avgTurnaround = "24.6h";

  return {
    id: `rep-${Date.now()}`,
    type: reportType,
    scope: scope,
    range: range,
    targetPerson: targetPerson,
    title: isPersonReport 
      ? `Person Sitrep: ${targetPerson} (${scope === 'all' ? 'All Repos' : scope})`
      : (isRepoReport ? `Repository Sitrep: ${scope}` : `Team Sitrep: All Repositories`),
    timestamp: "22 Nov 2026 • 21:30 UTC",
    openedCount,
    mergedCount,
    avgTurnaround,
    prs: activePrs
  };
}

function renderGeneratedReportHtml(rep) {
  return `
    <div class="card-header">
      <div>
        <div style="display:flex; align-items:center; gap:0.5rem; margin-bottom:0.25rem;">
          <h3 class="card-title">${rep.title}</h3>
          <span class="pill pill-info">${rep.type.toUpperCase()} REPORT</span>
        </div>
        <div class="mono muted" style="font-size:0.72rem;">
          Scope: <strong>${rep.scope}</strong> • Window: <strong>${rep.range.toUpperCase()}</strong> • Generated: ${rep.timestamp}
        </div>
      </div>
      <button class="btn btn-sm btn-secondary" data-rc-action="toast" data-rc-arg="Sitrep report copied to clipboard!">Copy Report</button>
    </div>

    <div style="display:grid; grid-template-columns:repeat(3, 1fr); gap:0.75rem; background:var(--bg-card-subtle); border:1px solid var(--border-subtle); border-radius:var(--radius-md); padding:0.85rem; margin-bottom:1.25rem; text-align:center;">
      <div>
        <div class="mono text-blue font-bold" style="font-size:1.25rem;">${rep.openedCount}</div>
        <div class="muted" style="font-size:0.68rem; text-transform:uppercase;">Active / Opened</div>
      </div>
      <div>
        <div class="mono text-healthy font-bold" style="font-size:1.25rem;">${rep.mergedCount}</div>
        <div class="muted" style="font-size:0.68rem; text-transform:uppercase;">Merged in Window</div>
      </div>
      <div>
        <div class="mono text-warning font-bold" style="font-size:1.25rem;">${rep.avgTurnaround}</div>
        <div class="muted" style="font-size:0.68rem; text-transform:uppercase;">Avg Turnaround</div>
      </div>
    </div>

    ${renderReportBody(rep)}
  `;
}

function renderReportBody(rep) {
  if (rep.type === "person") {
    const repos = rep.scope === "all" ? ["acme/api-server", "acme/web-app"] : [rep.scope];

    return repos.map(repo => {
      const devPrsInRepo = rep.prs.filter(p => p.repo === repo && p.author === rep.targetPerson);
      const reviewsInRepo = rep.prs.filter(p => p.repo === repo && p.reviewers && p.reviewers.some(r => r.name === rep.targetPerson));

      return `
        <div style="margin-bottom:1.25rem; border:1px solid var(--border); border-radius:var(--radius-md); padding:1rem; background:var(--bg-card-subtle);">
          <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:0.6rem;">
            <div style="display:flex; align-items:center; gap:0.5rem;">
              ${getRepoTagHtml(repo)}
              <strong style="font-size:0.88rem;">${repo}</strong>
            </div>
            <span class="mono muted" style="font-size:0.72rem;">${devPrsInRepo.length} authored, ${reviewsInRepo.length} reviewed</span>
          </div>

          <div style="font-size:0.8rem; line-height:1.5;">
            ${devPrsInRepo.map(p => `
              <div style="margin-bottom:0.4rem; display:flex; justify-content:space-between; align-items:center;">
                <span>• <strong>${p.state.toUpperCase()}</strong>: "${p.title}" <span class="mono muted">(${p.historySummary})</span></span>
                <button class="evidence-link" data-rc-action="open-pr" data-rc-arg="${p.id}">PR #${p.number}</button>
              </div>
            `).join("")}

            ${reviewsInRepo.map(p => `
              <div style="margin-bottom:0.4rem; display:flex; justify-content:space-between; align-items:center;">
                <span>• <strong class="text-blue">REVIEWED</strong>: PR #${p.number} authored by ${p.author}</span>
                <button class="evidence-link" data-rc-action="open-pr" data-rc-arg="${p.id}">PR #${p.number}</button>
              </div>
            `).join("")}

            ${devPrsInRepo.length === 0 && reviewsInRepo.length === 0 ? '<div class="muted">No direct activity in this repository.</div>' : ''}
          </div>
        </div>
      `;
    }).join("");
  } else if (rep.type === "repo") {
    const activeDevs = MOCK_DATA.developers.filter(d => isDevActiveInRepo(d.name, rep.scope));
    
    return activeDevs.map(dev => {
      const devPrs = rep.prs.filter(p => p.authorId === dev.id);
      return `
        <div style="margin-bottom:1rem; border-bottom:1px solid var(--border-subtle); padding-bottom:0.75rem;">
          <div style="display:flex; align-items:center; gap:0.5rem; margin-bottom:0.35rem;">
            <div class="avatar-sm" style="width:24px; height:24px; font-size:0.65rem; background:${dev.avatarColor}; color:#FFF;">${dev.initials}</div>
            <strong style="font-size:0.86rem;">${dev.name}</strong>
            <span class="muted" style="font-size:0.72rem;">(${dev.role})</span>
          </div>

          <ul style="padding-left:1.5rem; font-size:0.8rem; line-height:1.5;">
            ${devPrs.length > 0 ? devPrs.map(p => `
              <li>
                <strong>${p.state}</strong>: ${p.title} <span class="mono muted">(${p.historySummary})</span>
                <button class="evidence-link" data-rc-action="open-pr" data-rc-arg="${p.id}">PR #${p.number}</button>
              </li>
            `).join("") : '<li class="muted">No pull request activity recorded in window</li>'}
          </ul>
        </div>
      `;
    }).join("");
  } else {
    const repos = ["acme/api-server", "acme/web-app"];
    return repos.map(repo => `
      <div style="margin-bottom:1.5rem;">
        <div style="display:flex; align-items:center; gap:0.5rem; margin-bottom:0.75rem;">
          ${getRepoTagHtml(repo)}
          <strong style="font-size:0.95rem;">${repo}</strong>
        </div>

        <div style="display:flex; flex-direction:column; gap:0.75rem; padding-left:0.5rem;">
          ${MOCK_DATA.developers.filter(d => isDevActiveInRepo(d.name, repo)).map(dev => {
            const devPrs = rep.prs.filter(p => p.authorId === dev.id && p.repo === repo);
            return `
              <div style="background:var(--bg-card-subtle); border:1px solid var(--border-subtle); border-radius:var(--radius-sm); padding:0.65rem 0.85rem;">
                <div style="font-weight:700; font-size:0.84rem; margin-bottom:0.25rem;">${dev.name}</div>
                <div style="font-size:0.78rem; line-height:1.4;">
                  ${devPrs.length > 0 ? devPrs.map(p => `
                    <div style="display:flex; justify-content:space-between; align-items:center;">
                      <span>${p.state}: "${p.title}"</span>
                      <button class="evidence-link" data-rc-action="open-pr" data-rc-arg="${p.id}">PR #${p.number}</button>
                    </div>
                  `).join("") : '<span class="muted">Focusing on code reviews & backlog</span>'}
                </div>
              </div>
            `;
          }).join("")}
        </div>
      </div>
    `).join("");
  }
}

function reopenReportFromHistory(historyId) {
  const item = MOCK_DATA.generatedReportHistory.find(h => h.id === historyId);
  if (!item) return;

  STATE.activeReport = generateReportContent({
    scope: item.scope,
    range: item.range,
    targetPerson: item.targetPerson
  });

  const container = document.getElementById("active-report-container");
  if (container) {
    container.innerHTML = renderGeneratedReportHtml(STATE.activeReport);
  }
  showToast(`Loaded ${item.title}`);
}

/* ============================================================================
   15. REPORT GENERATOR MODAL
   ============================================================================ */
function openReportGeneratorModal(preselectedPerson = "all") {
  const overlay = document.getElementById("generic-modal-overlay");
  const box = document.getElementById("generic-modal-box");

  box.innerHTML = `
    <div style="padding:1.5rem; border-bottom:1px solid var(--border); display:flex; justify-content:space-between; align-items:center;">
      <h3 style="font-size:1.1rem; font-weight:700;">Sitrep Report Generator</h3>
      <button class="drawer-close-btn" data-rc-action="close-modal">&times;</button>
    </div>

    <div style="padding:1.5rem;" id="modal-report-form">
      <div style="margin-bottom:1.25rem;">
        <label style="display:block; font-size:0.75rem; color:var(--text-muted); margin-bottom:0.4rem; font-weight:600;">1. Select Repository Scope</label>
        ${buildRcDropdown({
          id: "gen-scope",
          selected: STATE.selectedScope,
          extraCls: "rc-dropdown-full",
          items: [
            { value: "all", label: "All repos (acme/api-server + acme/web-app)" },
            { value: "acme/api-server", label: "acme/api-server" },
            { value: "acme/web-app", label: "acme/web-app" }
          ]
        })}
      </div>

      <div style="margin-bottom:1.25rem;">
        <label style="display:block; font-size:0.75rem; color:var(--text-muted); margin-bottom:0.4rem; font-weight:600;">2. Date Range Presets</label>
        <div style="display:grid; grid-template-columns:repeat(4, 1fr); gap:0.5rem;" id="range-selector">
          <button type="button" class="btn btn-secondary active-range btn-primary" data-range="today" data-rc-action="select-range">Today</button>
          <button type="button" class="btn btn-secondary" data-range="yesterday" data-rc-action="select-range">Yesterday</button>
          <button type="button" class="btn btn-secondary" data-range="week" data-rc-action="select-range">This Week</button>
          <button type="button" class="btn btn-secondary" data-range="custom" data-rc-action="select-range">Custom</button>
        </div>
      </div>

      <div style="margin-bottom:1.5rem;">
        <label style="display:block; font-size:0.75rem; color:var(--text-muted); margin-bottom:0.4rem; font-weight:600;">3. Target Person (Optional)</label>
        ${buildRcDropdown({
          id: "gen-person",
          selected: preselectedPerson,
          extraCls: "rc-dropdown-full",
          items: [
            { value: "all", label: "Whole Team (Team or Repo Report)" },
            ...MOCK_DATA.developers.map(d => ({ value: d.name, label: `${d.name} (${d.role})` }))
          ]
        })}
      </div>

      <div style="display:flex; justify-content:flex-end; gap:0.75rem;">
        <button class="btn btn-secondary" data-rc-action="close-modal">Cancel</button>
        <button class="btn btn-primary" data-rc-action="generate-sitrep">
          Run Telemetry Generator
        </button>
      </div>
    </div>
  `;

  overlay.classList.add("open");
}

function selectRange(btn) {
  document.querySelectorAll("#range-selector button").forEach(b => b.classList.remove("active-range", "btn-primary"));
  btn.classList.add("active-range", "btn-primary");
}

function executeSitrepGeneration() {
  const form = document.getElementById("modal-report-form");
  const scope = document.getElementById("gen-scope")?.getAttribute("data-selected") || "all";
  const person = document.getElementById("gen-person")?.getAttribute("data-selected") || "all";
  const rangeBtn = document.querySelector("#range-selector .active-range");
  const range = rangeBtn ? rangeBtn.getAttribute("data-range") : "today";

  form.innerHTML = `
    <div style="text-align:center; padding:2rem 1rem;">
      <div class="pulse-indicator" style="width:22px; height:22px; margin:0 auto 1.5rem;"></div>
      <div style="font-weight:700; font-size:1rem; margin-bottom:0.35rem;" id="gen-step-text">Collecting activity across repositories...</div>
      <p class="muted mono" style="font-size:0.75rem;">Reconciling commits, PR lifecycles, and Jira ticket updates...</p>
    </div>
  `;

  setTimeout(() => {
    const stepEl = document.getElementById("gen-step-text");
    if (stepEl) stepEl.textContent = "Summarizing sitrep and verifying evidence links...";
  }, 650);

  setTimeout(() => {
    const report = generateReportContent({ scope, range, targetPerson: person });
    STATE.activeReport = report;

    MOCK_DATA.generatedReportHistory.unshift({
      id: report.id,
      title: report.title,
      type: report.type,
      scope: report.scope,
      range: report.range,
      targetPerson: report.targetPerson,
      createdAt: "Just now"
    });

    closeModal();
    window.location.hash = "#/reports";
    showToast(`Generated: ${report.title}`);
  }, 1300);
}

function closeModal() {
  const overlay = document.getElementById("generic-modal-overlay");
  if (overlay) overlay.classList.remove("open");
}

/* ============================================================================
   16. SCREEN 10: SETTINGS (PM)
   ============================================================================ */
function renderSettingsScreen(container) {
  container.innerHTML = `
    <div style="margin-bottom:1.5rem;">
      <h2 style="font-size:1.35rem; font-weight:800; letter-spacing:-0.02em;">Sitrep Settings & Alert Thresholds</h2>
      <p class="muted" style="font-size:0.82rem;">Configure automated signal detection boundaries across repositories.</p>
    </div>

    <div class="card" style="max-width:800px;">
      <div class="card-header">
        <h3 class="card-title">Multi-Repo Telemetry Rules</h3>
        <span class="pill pill-info">Tunable Heuristics</span>
      </div>

      <div class="settings-form-grid">
        <div class="settings-field-row">
          <div>
            <div style="font-weight:700; font-size:0.9rem;">Stale Pull Request Threshold</div>
            <div class="settings-field-desc">Flag PRs with no reviewer comments or commits after N days (applied to each repo).</div>
          </div>
          <div style="display:flex; align-items:center; gap:0.5rem;">
            <input type="number" class="form-control" style="width:70px; text-align:center; border-radius:var(--radius-pill);" value="${MOCK_DATA.settings.stalePrDays}" min="1" max="14" data-rc-change="setting-int" data-rc-arg="stalePrDays">
            <span class="mono muted" style="font-size:0.8rem;">Days</span>
          </div>
        </div>

        <div class="settings-field-row">
          <div>
            <div style="font-weight:700; font-size:0.9rem;">Large PR Warning Threshold</div>
            <div class="settings-field-desc">Warn when total diff lines (additions + deletions) exceed this value to prevent review bottlenecks.</div>
          </div>
          <div style="display:flex; align-items:center; gap:0.5rem;">
            <input type="number" class="form-control" style="width:90px; text-align:center; border-radius:var(--radius-pill);" value="${MOCK_DATA.settings.largePrLines}" step="100" min="200" data-rc-change="setting-int" data-rc-arg="largePrLines">
            <span class="mono muted" style="font-size:0.8rem;">Lines</span>
          </div>
        </div>

        <div class="settings-field-row">
          <div>
            <div style="font-weight:700; font-size:0.9rem;">Signal Quiet (Inactivity) Warning</div>
            <div class="settings-field-desc">Flag when an engineer has no commits or PR interactions for N days (labeled strictly as "No GitHub activity").</div>
          </div>
          <div style="display:flex; align-items:center; gap:0.5rem;">
            <input type="number" class="form-control" style="width:70px; text-align:center; border-radius:var(--radius-pill);" value="${MOCK_DATA.settings.inactivityDays}" min="1" max="7" data-rc-change="setting-int" data-rc-arg="inactivityDays">
            <span class="mono muted" style="font-size:0.8rem;">Days</span>
          </div>
        </div>

        <div class="settings-field-row">
          <div>
            <div style="font-weight:700; font-size:0.9rem;">Daily Sitrep Broadcast Time</div>
            <div class="settings-field-desc">Scheduled time when morning multi-repo digest is compiled for Slack and Email.</div>
          </div>
          <div style="display:flex; align-items:center; gap:0.5rem;">
            <input type="text" class="form-control" style="width:110px; text-align:center; border-radius:var(--radius-pill);" value="${MOCK_DATA.settings.sitrepTime}" data-rc-change="setting-str" data-rc-arg="sitrepTime">
          </div>
        </div>
      </div>

      <div class="privacy-callout-box">
        <div style="display:flex; align-items:center; gap:0.5rem; margin-bottom:0.35rem;">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" class="text-healthy" stroke-width="2.2">
            <path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"></path>
          </svg>
          <span style="font-weight:800; font-size:0.9rem; color:var(--text-main);">RollCall Ethical Engineering Guarantee</span>
        </div>
        <p style="font-size:0.82rem; color:var(--text-secondary); line-height:1.5;">
          "RollCall shows work signals, not productivity scores."
          The product does not rank engineers by commits or lines of code, measure keystrokes, track screen time, or assign scores. It exists solely to eliminate repetitive status meetings while providing clear, blocker-free visibility.
        </p>
      </div>

      <div style="display:flex; justify-content:flex-end; margin-top:1.5rem;">
        <button class="btn btn-primary" data-rc-action="toast" data-rc-arg="Threshold rules updated in memory.">Save Threshold Rules</button>
      </div>
    </div>
  `;
}

function toggleChannel(channel, isEnabled) {
  MOCK_DATA.settings.channels[channel] = isEnabled;
  showToast(`Delivery channel ${channel} updated.`);
}

/* ============================================================================
   17. DRAWERS: PR & TASK DETAILS
   ============================================================================ */
function initDrawersAndModals() {
  const prClose = document.getElementById("pr-drawer-close");
  const prOverlay = document.getElementById("pr-drawer-overlay");
  if (prClose) prClose.addEventListener("click", closePrDrawer);
  if (prOverlay) {
    prOverlay.addEventListener("click", (e) => {
      if (e.target === prOverlay) closePrDrawer();
    });
  }

  const taskClose = document.getElementById("task-drawer-close");
  const taskOverlay = document.getElementById("task-drawer-overlay");
  if (taskClose) taskClose.addEventListener("click", closeTaskDrawer);
  if (taskOverlay) {
    taskOverlay.addEventListener("click", (e) => {
      if (e.target === taskOverlay) closeTaskDrawer();
    });
  }

  window.addEventListener("keydown", (e) => {
    if (e.key === "Escape") {
      closePrDrawer();
      closeTaskDrawer();
      closeModal();
    }
  });
}

function openPrDrawer(prId) {
  const pr = MOCK_DATA.pullRequests.find(p => p.id === prId || p.number === prId);
  if (!pr) return;

  const overlay = document.getElementById("pr-drawer-overlay");
  const repoEl = document.getElementById("pr-drawer-repo");
  const titleEl = document.getElementById("pr-drawer-title");
  const contentEl = document.getElementById("pr-drawer-content");

  repoEl.innerHTML = `${getRepoTagHtml(pr.repo)} <span style="margin-left:6px;">#${pr.number}</span>`;
  titleEl.textContent = pr.title;

  const linkedCommits = MOCK_DATA.commits.filter(c => c.linkedPr === pr.number);

  contentEl.innerHTML = `
    <div class="drawer-section" style="background:var(--bg-card-subtle); border:1px solid var(--border); border-radius:var(--radius-md); padding:1rem;">
      <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:0.75rem;">
        <span class="pill ${getPrStatePillClass(pr.state)}">${pr.state}</span>
        <span class="mono muted" style="font-size:0.75rem;">Branch: ${pr.branch}</span>
      </div>

      <div style="display:grid; grid-template-columns:repeat(2, 1fr); gap:0.75rem; font-size:0.78rem;">
        <div>
          <span class="muted">Author:</span> <strong>${pr.author}</strong>
        </div>
        <div>
          <span class="muted">CI Checks:</span> 
          <span class="pill ${pr.ciStatus === 'passing' ? 'pill-healthy' : 'pill-danger'}" style="font-size:0.65rem;">${pr.ciStatus}</span>
        </div>
        <div>
          <span class="muted">Diff Size:</span> 
          <span class="mono"><strong class="text-healthy">+${pr.additions}</strong> / <strong class="text-danger">-${pr.deletions}</strong> lines</span>
        </div>
        <div>
          <span class="muted">Age:</span> <strong>${pr.ageFormatted}</strong>
        </div>
      </div>
    </div>

    ${pr.isProblem ? `
      <div class="drawer-section" style="background:var(--accent-red-bg); border:1px solid var(--accent-red-border); border-radius:var(--radius-md); padding:0.85rem;">
        <div style="display:flex; align-items:center; gap:0.4rem; color:var(--accent-red); font-weight:700; font-size:0.82rem; margin-bottom:0.25rem;">
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="10"></circle><line x1="12" y1="8" x2="12" y2="12"></line><line x1="12" y1="16" x2="12.01" y2="16"></line></svg>
          ${pr.problemType}
        </div>
        <p style="font-size:0.78rem; color:var(--text-main);">${pr.problemDescription}</p>
      </div>
    ` : ''}

    <div class="drawer-section">
      <div class="drawer-section-title">Summary & Description</div>
      <p style="font-size:0.82rem; color:var(--text-secondary); line-height:1.45;">${pr.description}</p>
    </div>

    <div class="drawer-section">
      <div class="drawer-section-title">Review Status & Timeline</div>
      ${pr.reviewers.length > 0 ? pr.reviewers.map(r => `
        <div style="display:flex; align-items:center; justify-content:space-between; background:var(--bg-secondary); border:1px solid var(--border-subtle); border-radius:var(--radius-sm); padding:0.6rem 0.75rem; margin-bottom:0.4rem; font-size:0.78rem;">
          <div style="display:flex; align-items:center; gap:0.4rem;">
            <span style="font-weight:600;">${r.name}</span>
            ${r.isCrossRepo ? '<span class="pill pill-info" style="font-size:0.6rem;">CROSS-REPO</span>' : ''}
          </div>
          <span class="pill ${r.status === 'APPROVED' ? 'pill-healthy' : (r.status === 'CHANGES_REQUESTED' ? 'pill-danger' : 'pill-warning')}">${r.status}</span>
        </div>
      `).join("") : '<div class="muted" style="font-size:0.75rem;">No designated reviewers assigned.</div>'}
    </div>

    ${pr.linkedTask ? `
      <div class="drawer-section">
        <div class="drawer-section-title">Linked Jira Ticket</div>
        <div style="display:flex; align-items:center; justify-content:space-between; background:var(--bg-card-subtle); border:1px solid var(--border); border-radius:var(--radius-sm); padding:0.75rem;">
          <span class="mono" style="font-weight:700; color:var(--accent-blue);">${pr.linkedTask}</span>
          <button class="btn btn-sm btn-secondary" data-rc-action="open-task" data-rc-arg="${pr.linkedTask}">Open Ticket &rarr;</button>
        </div>
      </div>
    ` : ''}

    <div class="drawer-section">
      <div class="drawer-section-title">Linked Commits (${linkedCommits.length})</div>
      <div style="display:flex; flex-direction:column; gap:0.4rem;">
        ${linkedCommits.map(c => `
          <div style="background:var(--bg-card-subtle); border:1px solid var(--border-subtle); border-radius:var(--radius-sm); padding:0.55rem 0.75rem; font-size:0.76rem;">
            <div style="display:flex; justify-content:space-between; margin-bottom:0.2rem;">
              <span class="mono text-blue font-bold">${c.hash}</span>
              <span class="muted">${c.time}</span>
            </div>
            <div>${c.message}</div>
          </div>
        `).join("")}
      </div>
    </div>
  `;

  overlay.style.display = "block";
  setTimeout(() => overlay.classList.add("open"), 10);
}

function closePrDrawer() {
  const overlay = document.getElementById("pr-drawer-overlay");
  if (!overlay) return;
  overlay.classList.remove("open");
  setTimeout(() => { overlay.style.display = "none"; }, 250);
}

function openTaskDrawer(taskKey) {
  const task = MOCK_DATA.tasks.find(t => t.key === taskKey);
  if (!task) return;

  const overlay = document.getElementById("task-drawer-overlay");
  const keyEl = document.getElementById("task-drawer-key");
  const titleEl = document.getElementById("task-drawer-title");
  const contentEl = document.getElementById("task-drawer-content");

  keyEl.innerHTML = `${task.key} • ${getRepoTagHtml(task.repo)} • ${task.priority} Priority`;
  titleEl.textContent = task.title;

  const linkedPr = task.linkedPrId ? MOCK_DATA.pullRequests.find(p => p.id === task.linkedPrId) : null;

  contentEl.innerHTML = `
    <div class="drawer-section" style="background:var(--bg-card-subtle); border:1px solid var(--border); border-radius:var(--radius-md); padding:1rem;">
      <div style="display:flex; justify-content:space-between; align-items:center; margin-bottom:0.75rem;">
        <span class="pill ${task.status === 'Done' ? 'pill-healthy' : 'pill-info'}">${task.status}</span>
        <span class="mono muted" style="font-size:0.75rem;">Due: ${task.dueDate}</span>
      </div>

      <div style="margin-top:0.75rem;">
        <label style="display:block; font-size:0.72rem; color:var(--text-muted); margin-bottom:0.25rem;">Assigned Developer (Editable)</label>
        ${buildRcDropdown({
          id: "task-assignee-select",
          selected: task.assignee,
          extraCls: "rc-dropdown-full",
          items: MOCK_DATA.developers.map(dev => ({
            value: dev.name,
            label: `${dev.name} (${dev.role.split(' ')[0]})`
          })),
          onchange: `updateTaskAssignee(${JSON.stringify(task.key)}, VALUE)`
        })}
      </div>
    </div>

    ${task.isMismatch ? `
      <div class="drawer-section" style="background:var(--accent-red-bg); border:1px solid var(--accent-red-border); border-radius:var(--radius-md); padding:0.85rem;">
        <div style="color:var(--accent-red); font-weight:700; font-size:0.82rem; margin-bottom:0.25rem;">
          ⚠️ STATUS MISALIGNMENT DETECTED
        </div>
        <p style="font-size:0.78rem; color:var(--text-main);">${task.mismatchReason}</p>
      </div>
    ` : ''}

    <div class="drawer-section">
      <div class="drawer-section-title">Issue Description</div>
      <p style="font-size:0.82rem; color:var(--text-secondary); line-height:1.45;">${task.description}</p>
    </div>

    <div class="drawer-section">
      <div class="drawer-section-title">Telemetry Progress</div>
      <div style="background:var(--bg-secondary); border:1px solid var(--border-subtle); border-radius:var(--radius-sm); padding:0.75rem; font-size:0.8rem;">
        ${task.progress}
      </div>
    </div>

    ${linkedPr ? `
      <div class="drawer-section">
        <div class="drawer-section-title">Linked GitHub Pull Request</div>
        <div style="display:flex; align-items:center; justify-content:space-between; background:var(--bg-card-subtle); border:1px solid var(--border); border-radius:var(--radius-sm); padding:0.75rem;">
          <div>
            <div style="font-weight:600; font-size:0.85rem;">#${linkedPr.number} • ${linkedPr.title}</div>
            <div class="mono muted" style="font-size:0.72rem;">State: ${linkedPr.state} • Repo: ${linkedPr.repo}</div>
          </div>
          <button class="btn btn-sm btn-secondary" data-rc-action="open-pr" data-rc-arg="${linkedPr.id}">Open PR &rarr;</button>
        </div>
      </div>
    ` : ''}
  `;

  overlay.style.display = "block";
  setTimeout(() => overlay.classList.add("open"), 10);
}

function updateTaskAssignee(taskKey, newAssignee) {
  const task = MOCK_DATA.tasks.find(t => t.key === taskKey);
  if (!task) return;
  task.assignee = newAssignee;
  const dev = MOCK_DATA.developers.find(d => d.name === newAssignee);
  if (dev) task.assigneeId = dev.id;

  showToast(`Updated assignee for ${taskKey} to ${newAssignee}`);
  if (window.location.hash.startsWith("#/tasks")) {
    renderTasksBoardScreen(document.getElementById("app-view"));
  }
}

function closeTaskDrawer() {
  const overlay = document.getElementById("task-drawer-overlay");
  if (!overlay) return;
  overlay.classList.remove("open");
  setTimeout(() => { overlay.style.display = "none"; }, 250);
}

/* ============================================================================
   18. THEME TOGGLE, CLOCK & APP BOOTSTRAP
   ============================================================================ */
function initThemeAndClock() {
  const toggleBtn = document.getElementById("theme-toggle");
  toggleBtn.addEventListener("click", () => {
    const html = document.documentElement;
    const current = html.getAttribute("data-theme") || "dark";
    const next = current === "dark" ? "light" : "dark";
    html.setAttribute("data-theme", next);
    STATE.currentTheme = next;
    showToast(`Theme switched to ${next} mode`);
  });

  const openBtn = document.getElementById("mobile-sidebar-open");
  const closeBtn = document.getElementById("mobile-sidebar-close");
  const sidebar = document.getElementById("sidebar");

  if (openBtn) openBtn.addEventListener("click", () => sidebar.classList.add("open"));
  if (closeBtn) closeBtn.addEventListener("click", () => sidebar.classList.remove("open"));
}

function closeMobileSidebar() {
  const sidebar = document.getElementById("sidebar");
  if (sidebar) sidebar.classList.remove("open");
}

function showToast(message, type = "info") {
  const container = document.getElementById("toast-container");
  if (!container) return;

  const toast = document.createElement("div");
  toast.className = `toast ${type === 'success' ? 'toast-success' : (type === 'error' ? 'toast-error' : '')}`;
  toast.innerHTML = `
    <span class="dot dot-green"></span>
    <span>${message}</span>
  `;

  container.appendChild(toast);
  setTimeout(() => {
    toast.style.opacity = "0";
    toast.style.transform = "translateY(10px)";
    setTimeout(() => toast.remove(), 250);
  }, 3200);
}

/* ============================================================================
   19. GLOBAL SEARCH (⌘K) & KEYBOARD SHORTCUTS
   ============================================================================ */
function handleGlobalSearch(query) {
  const dropdown = document.getElementById("search-results-dropdown");
  if (!dropdown) return;

  const q = (query || "").trim().toLowerCase();
  if (!q) {
    dropdown.style.display = "none";
    dropdown.innerHTML = "";
    return;
  }

  // Search PRs
  const matchingPrs = MOCK_DATA.pullRequests.filter(p => 
    p.title.toLowerCase().includes(q) ||
    p.number.toString().includes(q) ||
    p.branch.toLowerCase().includes(q) ||
    p.author.toLowerCase().includes(q)
  ).slice(0, 4);

  // Search Tasks
  const matchingTasks = MOCK_DATA.tasks.filter(t => 
    t.key.toLowerCase().includes(q) ||
    t.title.toLowerCase().includes(q) ||
    t.assignee.toLowerCase().includes(q)
  ).slice(0, 4);

  // Search Developers
  const matchingDevs = MOCK_DATA.developers.filter(d => 
    d.name.toLowerCase().includes(q) ||
    d.role.toLowerCase().includes(q) ||
    d.github.toLowerCase().includes(q)
  ).slice(0, 4);

  if (matchingPrs.length === 0 && matchingTasks.length === 0 && matchingDevs.length === 0) {
    dropdown.innerHTML = `<div class="muted" style="padding:1rem; text-align:center; font-size:0.8rem;">No telemetry results found for "${query}"</div>`;
    dropdown.style.display = "block";
    return;
  }

  let html = "";

  if (matchingPrs.length > 0) {
    html += `<div class="search-result-category">Pull Requests</div>`;
    html += matchingPrs.map(pr => `
      <div class="search-result-item" data-rc-action="open-pr-search" data-rc-arg="${pr.id}">
        <div class="search-result-left">
          <span class="mono text-blue font-bold">#${pr.number}</span>
          <span class="search-result-title">${pr.title}</span>
        </div>
        <div style="display:flex; align-items:center; gap:0.4rem;">
          <span class="pill ${getPrStatePillClass(pr.state)}" style="font-size:0.65rem;">${pr.state}</span>
          ${getRepoTagHtml(pr.repo)}
        </div>
      </div>
    `).join("");
  }

  if (matchingTasks.length > 0) {
    html += `<div class="search-result-category">Jira Tasks</div>`;
    html += matchingTasks.map(t => `
      <div class="search-result-item" data-rc-action="open-task-search" data-rc-arg="${t.key}">
        <div class="search-result-left">
          <span class="mono text-blue font-bold">${t.key}</span>
          <span class="search-result-title">${t.title}</span>
        </div>
        <span class="pill pill-neutral" style="font-size:0.65rem;">${t.status}</span>
      </div>
    `).join("");
  }

  if (matchingDevs.length > 0) {
    html += `<div class="search-result-category">Team Members</div>`;
    html += matchingDevs.map(d => `
      <div class="search-result-item" data-rc-action="nav-search" data-rc-hash="#/developer?dev=${encodeURIComponent(d.name)}">
        <div class="search-result-left">
          <div class="avatar-sm" style="width:24px; height:24px; font-size:0.65rem; background:${d.avatarColor}; color:#FFF;">
            ${d.initials}
          </div>
          <div>
            <span class="search-result-title">${d.name}</span>
            <span class="muted" style="font-size:0.7rem; margin-left:6px;">${d.role}</span>
          </div>
        </div>
        <span class="mono muted" style="font-size:0.7rem;">@${d.github}</span>
      </div>
    `).join("");
  }

  dropdown.innerHTML = html;
  dropdown.style.display = "block";
}

function closeSearchDropdown() {
  const dropdown = document.getElementById("search-results-dropdown");
  if (dropdown) dropdown.style.display = "none";
}

function initSearchAndShortcuts() {
  window.addEventListener("keydown", (e) => {
    if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "k") {
      e.preventDefault();
      const searchInput = document.getElementById("global-search-input");
      if (searchInput) {
        searchInput.focus();
        searchInput.select();
      }
    }
  });

  document.addEventListener("click", (e) => {
    const searchBox = document.querySelector(".topbar-search-box");
    if (searchBox && !searchBox.contains(e.target)) {
      closeSearchDropdown();
    }
  });
}

function initDemoDelegation() {
  document.addEventListener("click", (e) => {
    const el = e.target.closest("[data-rc-action]");
    if (!el) return;
    if (el.getAttribute("data-rc-stop") === "1") e.stopPropagation();
    const action = el.getAttribute("data-rc-action");
    const arg = el.getAttribute("data-rc-arg");
    switch (action) {
      case "dropdown-select": rcDropdownSelect(el.getAttribute("data-rc-id"), el); break;
      case "dropdown-toggle": rcToggleDropdown(el.getAttribute("data-rc-id")); break;
      case "nav": window.location.hash = el.getAttribute("data-rc-hash"); break;
      case "login-role":
        switchRole(el.getAttribute("data-rc-role"));
        window.location.hash = el.getAttribute("data-rc-hash");
        break;
      case "onboarding-step": goToOnboardingStep(Number(arg)); break;
      case "toggle-integration": toggleIntegration(arg); break;
      case "toast": showToast(arg); break;
      case "start-ingestion": startDataIngestion(); break;
      case "open-report-modal": arg ? openReportGeneratorModal(arg) : openReportGeneratorModal(); break;
      case "copy-standup": copyStandupForSlack(); break;
      case "open-pr": openPrDrawer(Number(arg)); break;
      case "open-task": openTaskDrawer(arg); break;
      case "profile-tab": switchProfileTab(arg); break;
      case "pr-view": togglePrView(arg); break;
      case "reopen-report": reopenReportFromHistory(arg); break;
      case "close-modal": closeModal(); break;
      case "select-range": selectRange(el); break;
      case "generate-sitrep": executeSitrepGeneration(); break;
      case "open-pr-search": openPrDrawer(Number(arg)); closeSearchDropdown(); break;
      case "open-task-search": openTaskDrawer(arg); closeSearchDropdown(); break;
      case "nav-search": window.location.hash = el.getAttribute("data-rc-hash"); closeSearchDropdown(); break;
      default: break;
    }
  });

  document.addEventListener("submit", (e) => {
    const form = e.target.closest("[data-rc-submit]");
    if (!form) return;
    if (form.getAttribute("data-rc-submit") === "nav-dashboard") {
      e.preventDefault();
      window.location.hash = "#/dashboard";
    }
  });

  document.addEventListener("input", (e) => {
    const el = e.target.closest("[data-rc-input]");
    if (!el) return;
    if (el.getAttribute("data-rc-input") === "pr-search") {
      applyPrFilter("search", el.value);
    }
  });

  document.addEventListener("change", (e) => {
    const el = e.target.closest("[data-rc-change]");
    if (!el) return;
    const action = el.getAttribute("data-rc-change");
    const arg = el.getAttribute("data-rc-arg");
    if (action === "toggle-channel") toggleChannel(arg, el.checked);
    else if (action === "setting-int") MOCK_DATA.settings[arg] = parseInt(el.value, 10);
    else if (action === "setting-str") MOCK_DATA.settings[arg] = el.value;
  });

  document.addEventListener("mouseover", (e) => {
    const el = e.target.closest("[data-rc-hover-label]");
    if (!el) return;
    showVelocityTooltip(
      e,
      el.getAttribute("data-rc-hover-label"),
      Number(el.getAttribute("data-rc-hover-x")),
      Number(el.getAttribute("data-rc-hover-y"))
    );
  });

  document.addEventListener("mouseout", (e) => {
    const el = e.target.closest("[data-rc-hover-out]");
    if (el) hideVelocityTooltip();
  });
}

window.addEventListener("DOMContentLoaded", () => {
  const isDemo = new URLSearchParams(window.location.search).get("demo") === "1";
  initThemeAndClock();
  initSearchAndShortcuts();

  if (!isDemo) {
    const liveApp = createLiveApp();
    liveApp.bootstrap();
    return;
  }

  initDemoDelegation();
  const globalSearchInput = document.getElementById("global-search-input");
  if (globalSearchInput) {
    globalSearchInput.addEventListener("input", () => handleGlobalSearch(globalSearchInput.value));
  }

  const demoBadge = document.getElementById("demo-data-badge");
  if (demoBadge) demoBadge.style.display = "inline-flex";
  const brandSub = document.getElementById("brand-sub");
  if (brandSub) brandSub.textContent = "Demo data";
  const footerNote = document.getElementById("footer-mode-note");
  if (footerNote) footerNote.textContent = "Demo mode — showing mock data.";
  const logoutBtn = document.getElementById("logout-btn");
  if (logoutBtn) {
    logoutBtn.addEventListener("click", () => {
      const url = new URL(window.location.href);
      url.searchParams.delete("demo");
      url.hash = "#/login";
      window.location.href = url.toString();
    });
  }

  renderSidebarNav();
  updateUserDisplay();
  initRoleSwitcher();
  initScopeSwitcher();
  initDrawersAndModals();
  initRouter();
});
