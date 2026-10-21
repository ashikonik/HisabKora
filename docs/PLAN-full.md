# HisabKora — End-to-End MVP Build & Deployment Plan

## Project Rename (decided during planning)

The project is being renamed from **"Taka Track"** to **"HisabKora"** (হিসাবকরা — "keep the accounts / do the accounting").

**Why this name:**
- Directly describes the product: an app that keeps your accounts for you.
- Authentic Bengali, meaningful to the target user (Bangladesh market, per spec §1).
- Short, two words, easy to say and spell for a Bangladeshi user.

**Collision check performed** against the live Google Play Store catalogue (search results parsed from `play.google.com/store/search?c=apps`):

| Candidate | Result |
|---|---|
| `takatrack` (current) | ❌ **Taken** — `com.mrmredul.takatrack`, `com.mstech.takatrack` |
| `paisa` | ❌ Crowded — ~18 finance apps incl. `com.paisa.myapp`, `com.dailypaisa.app` |
| `khata` | ❌ Crowded — `com.khata.academy`, `com.ledger.khata`, `app.hisabkhata`, and more |
| `hisab` | ❌ Crowded — `com.hisab.app`, `com.hisab.tracker`, `app.hisabkhata`, and more |
| `khoroch` | ❌ Taken — `com.hisab.khoroch`, `com.khoroch.shop` |
| **`hisabkora`** | ✅ **Clear** — 13 fuzzy matches returned, all unrelated (substring "calc" hits); no finance app holds the name |

**Full rename scope (as requested):**

| Surface | Old → New |
|---|---|
| Repo folder | `~/Projects/TakaTrack` → `~/Projects/HisabKora` |
| Kotlin package | `com.takatrack` → `com.hisabkora` |
| `applicationId` | `com.takatrack.app` → `com.hisabkora.app` |
| App display label | `Taka Track` → `HisabKora` |
| Backend route prefix | `/api/takatrack` → `/api/hisabkora` |
| Web `<title>` / brand | `Taka Track` → `HisabKora` |
| Skill & agent filenames | `takatrack-context` → `hisabkora-context` |
| Spec `.docx` files | Kept as-is — they are the historical submission record and are not code. The project overview text inside still says "Taka Track"; a note in `README.md` records the rename and why. |

Because the rename touches every identifier, it happens **first, before any code is written**, so no code is ever written against the old name.

---

## Context

You have a finalized project spec (`Taka_Track_Project_Overview_final.docx`) for a class project at East West University (Group 3, CSE495, submitted 7 Oct 2026). The doc describes an Android app + web dashboard that automates personal expense tracking by parsing financial SMS (bKash, Nagad, Rocket, Upay, banks, telco, utilities), scanning receipts via OCR, budgeting, reporting, and shared expense groups.

The repo at `/home/biloi/Projects/HisabKora/` currently contains **only the two `.docx` spec files**. No code exists yet. This plan covers:

1. Building the end-to-end MVP (Kotlin/Compose Android + Node/TS backend + React web dashboard).
2. **Reusing your existing ECC pipeline** at `/home/biloi/Projects/ECC` — the `orch-build-mvp` skill plus the matching agents — so the work follows your established workflow instead of being improvised.
3. **Harvesting relevant skills and agents from ECC into this directory** so future HisabKora work doesn't reach back across projects.
4. Creating **new project-specific skills/agents** as we encounter reusable patterns (e.g., SMS parser template, OCR review, deploy checklist).
5. Deploying to free-tier cloud (Render + Vercel + Neon/Supabase) while remaining runnable locally via Docker Compose + Android emulator.

---

## Critical Constraint Discovered During Planning

**Google Play restricts `READ_SMS` and `RECEIVE_SMS` permissions** (since 2023, tightened through 2025–2026). Only apps whose declared core purpose is SMS handling (default SMS app, OTP autofill, financial transaction logging with prior approval) can use these freely. For other apps, Play rejects submission.

**Implication for the MVP:**

- The full SMS-auto-capture feature set ships **sideload-only** for the course demo (matches the spec — a class project, not a Play Store launch).
- The app must function **without** SMS auto-capture: receipt OCR + manual entry are the "always works" path. SMS is the "enhanced" path requiring sideload + runtime permission grant.
- The trade-off is documented in `README.md`.

---

## Pipeline: Use the ECC Orchestrator

We will **not** invent a workflow. We will use ECC's existing `orch-build-mvp` skill, which is already wired to the GAN harness (`/gan-build` generator/evaluator loop) and to:

- `/feature-dev`, `/plan`, `/code-review`, `/build-fix`, `/refactor-clean`, `tdd-workflow`.

The intended flow (ECC's orchestrator defines it; we follow it):

```
Phase 0   Read spec
Phase 1   Research (existing patterns, libs)
Phase 2   Plan (thin vertical slices, end-to-end first)
Phase 3   Scaffold slice 1             [GATE 1: user approves slice plan]
Phase 4   TDD implement slice 1
Phase 5   Code review (incl. security-reviewer)
Phase 6   Commit                       [GATE 2: user confirms]
          repeat 3–6 for each slice
```

For this project, the slice order (one end-to-end path first, per ECC's "vertical slice" rule):

1. **Slice 1 — Manual cash entry loop:** Compose UI → Room insert → dashboard list. The smallest path that proves the Android → Data → UI pipeline.
2. **Slice 2 — Receipt OCR path:** CameraX preview → ML Kit text recognition → regex merchant/date/total → Room insert → dashboard.
3. **Slice 3 — Backend + sync:** `POST /transactions` → Android sync worker → Postgres. Proves offline-first + cloud.
4. **Slice 4 — SMS auto-capture:** `SmsReceiver` (BroadcastReceiver) → parser registry → Room insert → ask user once to confirm. Sideload-only build flavour.
5. **Slice 5 — Web dashboard:** Login, transactions list, categories chart, PDF/Excel export, groups. Uses same API as Android.
6. **Slice 6 — Production deploy:** Render (API), Vercel (web), Neon (DB), GitHub Releases (APK), `deploy.md` ops doc.

---

## Tech Stack (decided with user)

| Layer | Choice |
|---|---|
| Android app | Kotlin · Jetpack Compose · Hilt · Room · ML Kit Text Recognition v2 · CameraX · WorkManager · Retrofit/OkHttp |
| Backend | Node.js · TypeScript · Fastify · Drizzle ORM · Postgres · JWT auth |
| Web dashboard | React · Vite · TanStack Query · Recharts · Tailwind · jspdf · exceljs |
| Local stack | Docker Compose (postgres + api + web) · Android emulator → `10.0.2.2:3000` |
| Cloud deploy | Render free (API) · Vercel free (web) · Neon free (postgres) · GitHub Releases (APK) |
| Testing | JUnit + Mockk (Android) · Vitest + Supertest (server) · Playwright (web) · Maestro (E2E Android) |

---

## Repo Layout (created by orch-pipeline scaffold)

```
/home/biloi/Projects/HisabKora/
├── docs/
│   ├── Taka_Track_Project_Overview.docx          (keep)
│   └── Taka_Track_Project_Overview_final.docx    (keep)
├── android/                                       (Kotlin)
├── backend/                                       (Node + TS)
├── web/                                           (React + Vite)
├── infra/
│   ├── docker-compose.yml
│   ├── render.yaml
│   └── vercel.json
├── .agents/                                       # skills + agents (see below)
├── .claude/                                       # settings, hook config
├── README.md
└── .gitignore
```

---

## ECC Integration: Harvester + Builder (this is the workflow you asked for)

### A. Harvest relevant skills and agents from ECC

A one-time copy step at the very start. We'll write a **`harvest-from-ecc` skill** that you can re-run whenever ECC updates.

**Source:** `/home/biloi/Projects/ECC/` (agents, skills, commands)

**Destination:** `/home/biloi/Projects/HisabKora/.agents/`

**Selected agents to copy (these are already battle-tested in ECC):**

| File | Used for |
|---|---|
| `agents/kotlin-reviewer.md` | PR review for `android/` |
| `agents/kotlin-build-resolver.md` | When Gradle fails |
| `agents/typescript-reviewer.md` | PR review for `backend/` and `web/` |
| `agents/react-reviewer.md` | Web PR review (lightweight alt of typescript-reviewer) |
| `agents/planner.md` | Slice planning |
| `agents/architect.md` | Cross-stack decisions |
| `agents/tdd-guide.md` | TDD discipline for each slice |
| `agents/build-error-resolver.md` | Catch-all for build/test failures |
| `agents/security-reviewer.md` | Trigger when SMS/auth/sync code lands |
| `agents/e2e-runner.md` | Playwright web + Maestro Android E2E |
| `agents/doc-updater.md` | Keep README and `deploy.md` honest |
| `agents/database-reviewer.md` | Postgres schema review |
| `agents/loop-operator.md` | Run the gan-build loop safely |

**Selected skills to copy (engine + recipes):**

| File | Used for |
|---|---|
| `skills/orch-pipeline/SKILL.md` | Gated pipeline engine — loaded by every orch-* skill |
| `skills/orch-build-mvp/SKILL.md` | **The primary flow for this project** |
| `skills/orch-add-feature/SKILL.md` | For adding a new feature mid-build |
| `skills/orch-fix-defect/SKILL.md` | For bug fixes during demo |
| `skills/orch-refine-code/SKILL.md` | Refactoring after MVP works |
| `skills/orch-change-feature/SKILL.md` | Tweak an existing feature |
| `skills/tdd-workflow/SKILL.md` | TDD discipline recipe |
| `skills/coding-standards/SKILL.md` | Project-wide code style baseline |
| `skills/api-design/SKILL.md` | Backend API consistency |
| `skills/backend-patterns/SKILL.md` | Server-side recipes |
| `skills/frontend-patterns/SKILL.md` | Compose + React patterns |
| `skills/security-review/SKILL.md` | Pre-commit security sweep |
| `skills/e2e-testing/SKILL.md` | E2E test recipes |
| `skills/verification-loop/SKILL.md` | "Did this actually work?" checklist |
| `skills/strategic-compact/SKILL.md` | Compresses long sessions without losing context |

**Selected commands to copy (slash-command equivalents):**

`commands/feature-dev.md`, `commands/plan.md`, `commands/code-review.md`, `commands/build-fix.md`, `commands/refactor-clean.md`, `commands/security-scan.md`, `commands/skill-create.md`, `commands/project-init.md`, `commands/test-coverage.md`.

Skill loading rules: the `.agents/skills/` folder takes precedence. The orch-* skills compose the other commands; we do **not** invoke commands directly except through them.

### B. New skills we will author in this project

These will be created **incrementally** as we find reusable patterns. Each one is small, single-purpose, and discoverable.

| New skill | When authored | Trigger / output |
|---|---|---|
| `harvest-from-ecc` | Day 1 | One-shot: re-syncs selected agents/skills from ECC into `.agents/`. Logs a `## Harvest log` entry per run. |
| `sms-parser-template` | Slice 4 | Stub + regex checklist for adding a new MFS/bank/telco SMS sender. |
| `sms-fixture-pack` | Slice 4 | Checked-in sample SMSs from bKash/Nagad/Rocket/Upay + telco + utility for parser tests. |
| `flutter-mlkit-receipt` (misnamer; let me call it) `android-mlkit-receipt` | Slice 2 | CameraX + ML Kit text-recognition wrapper with regex extractors for merchant/date/total. |
| `free-tier-deploy` | Slice 6 | One-command deploy to Render + Vercel + Neon; lists environment variables to set; produces a `deploy.md` ops doc; hits a `/health` endpoint to confirm. |
| `device-smoke-test` | Slice 6 | Guided checklist for verifying a build on both emulator and a physical phone (grant SMS permission, push test SMS, verify parse). Replaces the presentation-oriented demo skill. |
| `hisabkora-context` | Day 1 | Compact project summary that any agent/skill can load — answers "what is HisabKora" without re-reading the docx. |

### C. New agents we will author in this project

| New agent | Purpose |
|---|---|
| `sms-parser-curator.md` | Reviews new SMS parsers (using the `sms-parser-template` skill), checks tests cover bKash/Nagad/Rocket/Upay + banks + telco + utility regex, ensures no false-positive matches on OTPs. |
| `play-store-readiness.md` | Catalogs Play Store policy risks (READ_SMS, RECEIVE_SMS restricted permissions; data safety; target API levels) and suggests the sideload-only variant for this app. |
| `bd-mfs-format-watch.md` | For each MFS format change, opens an issue/PR with the old vs new format delta and a failing parser test. |

These new agents will be added to `.agents/agents/` so the orchestrator can dispatch to them just like the harvested ones.

All agents — harvested and authored — are **invisible tooling**. They never appear in commit authorship, per the Commit & Attribution Rules below.

### D. Tracking & state

- `.agents/CHANGELOG.md` — single source of truth for what was harvested from ECC, when, and what new skills/agents were authored. Append-only.
- ECC and HisabKora skill folders will diverge intentionally over time; the `harvest-from-ecc` skill is idempotent and can be re-run to pull only the changes. We'll **never** write back to ECC from this project.
- `.claude/settings.json` will reference `.agents/` paths so the project is self-contained on a fresh clone.

---

## Implementation Phases (mapped to orch-pipeline)

| Phase | What | Output |
|---|---|---|
| 0 | Run `harvest-from-ecc` skill; verify orch-build-mvp works here | `.agents/` populated, `.claude/settings.json` updated |
| 0 | Write `hisabkora-context` skill | Compact project context |
| 1 | Run `orch-build-mvp .final.docx` — slice plan | slice list, Gate 1 |
| 3 | Scaffold slice 1 | working minimal Compose + Room |
| 4–6 | Slice 1 → commit | first end-to-end path |
| 4–6 | Slice 2 (OCR) → commit | receipts working |
| 4–6 | Slice 3 (backend + sync) → commit | cloud sync works |
| 4–6 | Slice 4 (SMS) → commit | sideload build with SMS auto-capture |
| 4–6 | Slice 5 (web dashboard) → commit | dashboard live |
| 6 | Run `free-tier-deploy` skill, deploy to cloud | public URLs |
| Test | `docs/smoke-test.md` end-to-end checklist on emulator + physical phone | green checklist |

---

## Files to Create (high-level)

- `backend/{package.json, tsconfig.json, src/server.ts, src/routes/*.ts, src/db/schema.ts, Dockerfile}`
- `android/{build.gradle.kts, settings.gradle.kts, app/build.gradle.kts, app/src/main/AndroidManifest.xml, app/src/main/kotlin/com/hisabkora/**/*.kt}`
- `web/{package.json, vite.config.ts, src/main.tsx, src/pages/*.tsx, src/api/client.ts}`
- `infra/{docker-compose.yml, render.yaml, vercel.json}`
- `.agents/{agents,skills,commands}/...` (harvested + authored)
- `.claude/settings.json`, `.gitignore`, `README.md`, `deploy.md`, `docs/demo-script.md`

---

## Existing Code Reuse

- **Within this project:** none (greenfield).
- **Across projects:** heavy reuse from ECC — orchestrator engine, 12 agents, 15 skills, 9 commands listed above. The harvest happens once on Day 1; thereafter all HisabKora work uses its own `.agents/` so the ECC project stays untouched.

---

## Verification (end-to-end, run after slice 6)

1. **Local backend up:** `docker compose up` → `curl localhost:3000/health` → 200.
2. **Android compile:** `./gradlew assembleDebug` → APK in `app/build/outputs/apk/debug/`.
3. **Offline path:** emulator → manual entry → appears in app and in `adb shell sqlite3` Room DB.
4. **OCR path:** upload `docs/sample-receipt.png` (checked in) → merchant/date/total populated → user confirms → saved.
5. **SMS path (sideload build):** install `-sideloadRelease.apk` variant → grant `RECEIVE_SMS` → push crafted bKash SMS via emulator → parsed within 2s, TxnID + amount correct.
6. **Sync path:** log in on Android → toggle sync → offline transactions appear in Postgres (`SELECT COUNT(*) FROM transactions`).
7. **Web dashboard:** log in at deployed URL → same rows visible → PDF export downloads a matching file.
8. **Group split:** create a 60/40 split on web → balances show on Android → settles.
9. **Deploy:** API on Render returns 200 for 24h, web on Vercel returns 200, APK downloadable from GitHub Releases.
10. **Device smoke test:** repeat steps 1–8 above on a real physical phone using `-sideloadRelease.apk`, with a real bKash/SMS or a manually crafted SMS forwarded from another phone. Documented in `docs/real-device-testing.md`.

---

## Risks & Mitigations

| Risk | Mitigation |
|---|---|
| Google Play rejection | Sideload-only build variant + documented README |
| MFS SMS format change | One parser per sender, isolated file, captured by `sms-fixture-pack` |
| Free-tier cloud sleeps (Render) | UptimeRobot ping or Railway; documented in `deploy.md` |
| ECC update breaks harvested copy | `harvest-from-ecc` is re-runnable + idempotent; new agents/skills released as new files, never overwrite ours |
| 5-member coordination drift | orchestrator pipeline + Gate 1 / Gate 2 enforces human approval per slice |
| Bangla / handwritten receipts out of scope | `play-store-readiness` agent documents the boundary; spec already accepts |

---

## Out of Scope

- Itemized receipt line items (spec §4.2 future scope)
- Handwritten Bangla receipts
- Production Play Store listing
- ML-based merchant categorization (rule-based covers MVP)
- Bank-API integrations (per spec §2 these don't exist for Bangladesh)

---

## Confirmed Decisions

- **Solo project** — no course presentation, no team demo split. This is a personal build.
- **Source control:** local `git init` now; GitHub remote added later at deploy time.
- **Demo/test on both emulator and a physical Android phone.** Emulator is the primary dev loop; a sideload release APK is also built so real-device testing (real bKash/Nagad SMS) works.
- Consequently: `docs/demo-script.md` and the `demo-runbook` skill from the original draft are **dropped** — replaced by a plain `docs/smoke-test.md` checklist for verifying the build end-to-end, and a `docs/real-device-testing.md` guide for physical-phone SMS testing.

---

## Commit & Attribution Rules (hard constraint)

**No coding agent may ever appear as a co-author or contributor in this repository.**

Concretely, for every commit made in this project:

- Commit messages contain **only** the human author's intent. No `Co-Authored-By:` trailer, no `Generated with` line, no agent name, no tool name.
- `.gitconfig` local `user.name` / `user.email` resolve to the human owner only.
- No AI-agent identity is added via `git shortlog`, `.mailmap`, or any equivalent.
- The harvested ECC agents and skills are **local tooling only** — they read, plan, review, and help write code, but they never appear in the project's authorship metadata.
- This applies to squashed history too: when branches are merged or history is rewritten, no agent attribution is introduced.

Rationale: the repository represents the human author's own work product. The agent pipeline is an invisible implementation aid, not a participant in the project.
