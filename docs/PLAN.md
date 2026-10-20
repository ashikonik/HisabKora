# HisabKora — End-to-End MVP Build & Deployment Plan

> Full copy of the approved plan. Canonical original also lives at
> `/home/biloi/.puku-cli/plans/hidden-swimming-hollerith.md`.

## Project Rename (decided during planning)

Renamed from **"Taka Track"** to **"HisabKora"** (হিসাবকরা — "keep the accounts / do the accounting").

**Why:** directly describes the product; authentic Bengali; short and easy for the target market.

**Collision check performed** against the live Google Play Store catalogue:

| Candidate | Result |
|---|---|
| `takatrack` (original) | ❌ Taken — `com.mrmredul.takatrack`, `com.mstech.takatrack` |
| `paisa` | ❌ Crowded — `com.paisa.myapp`, `com.dailypaisa.app` |
| `khata` | ❌ Crowded — `com.khata.academy`, `com.ledger.khata` |
| `hisab` | ❌ Crowded — `com.hisab.app`, `com.hisab.tracker` |
| `khoroch` | ❌ Taken — `com.hisab.khoroch`, `com.khoroch.shop` |
| **`hisabkora`** | ✅ **Clear** — no finance app holds the name |

**Full rename scope:**

| Surface | Old → New |
|---|---|
| Repo folder | `~/Projects/TakaTrack` → `~/Projects/HisabKora` ✅ done |
| Kotlin package | `com.takatrack` → `com.hisabkora` |
| `applicationId` | `com.takatrack.app` → `com.hisabkora.app` |
| App display label | `Taka Track` → `HisabKora` |
| Backend route prefix | `/api/takatrack` → `/api/hisabkora` |
| Web `<title>` / brand | `Taka Track` → `HisabKora` |
| Skill & agent filenames | `takatrack-context` → `hisabkora-context` |
| Spec `.docx` files | Kept as-is — historical record, not code. Rename noted in `README.md`. |

---

## Context

Spec: `docs/Taka_Track_Project_Overview_final.docx` — East West University CSE495 project
describing an Android app + web dashboard that auto-tracks income and expenses from financial
SMS (bKash, Nagad, Rocket, Upay, banks, telco, utilities), receipt OCR, budgeting, reporting,
and shared expense groups.

This plan covers building the end-to-end MVP, reusing the ECC pipeline at
`/home/biloi/Projects/ECC`, harvesting tooling into `.agents/`, authoring project-specific
skills as patterns emerge, and deploying to free-tier cloud while remaining locally runnable.

---

## Critical Constraint

**Google Play restricts `READ_SMS` and `RECEIVE_SMS`** (since 2023, tightened through
2025–2026). Apps whose core purpose isn't SMS handling get rejected.

**Implication:**
- SMS auto-capture ships **sideload-only**.
- The app must work **without** it — receipt OCR + manual entry are the always-works path.
- Documented in `README.md`.

---

## Pipeline: ECC Orchestrator

Use ECC's existing `orch-build-mvp` skill (wired to the GAN harness and to `/feature-dev`,
`/plan`, `/code-review`, `/build-fix`, `/refactor-clean`, `tdd-workflow`).

```
Phase 0   Read spec
Phase 1   Research
Phase 2   Plan (thin vertical slices, end-to-end first)
Phase 3   Scaffold slice 1             [GATE 1: approve slice plan]
Phase 4   TDD implement
Phase 5   Code review (+ security-reviewer)
Phase 6   Commit                       [GATE 2: confirm]
          repeat 3–6 per slice
```

**Slice order:**

1. **Slice 1 — Manual entry loop:** Compose UI → Room insert → dashboard list. Proves the
   Android → Data → UI pipeline.
2. **Slice 2 — Receipt OCR:** CameraX → ML Kit text recognition → regex merchant/date/total →
   Room → dashboard.
3. **Slice 3 — Backend + sync:** API → Android sync worker → Postgres. Proves offline-first.
4. **Slice 4 — SMS auto-capture:** `SmsReceiver` → parser registry → Room → user confirm.
   Sideload-only flavour.
5. **Slice 5 — Web dashboard:** Login, transactions, charts, PDF/Excel export, groups.
6. **Slice 6 — Deploy:** Render + Vercel + Neon + GitHub Releases + `deploy.md`.

---

## Tech Stack

| Layer | Choice |
|---|---|
| Android | Kotlin · Compose · Hilt · Room · ML Kit Text Recognition v2 · CameraX · WorkManager · Retrofit |
| Backend | Node.js · TypeScript · Fastify · Drizzle ORM · Postgres · JWT auth |
| Web | React · Vite · TanStack Query · Recharts · Tailwind · jspdf · exceljs |
| Local | Docker Compose (postgres + api + web) · emulator → `10.0.2.2:3000` |
| Cloud | Render (API) · Vercel (web) · Neon (postgres) · GitHub Releases (APK) |
| Tests | JUnit + Mockk · Vitest + Supertest · Playwright · Maestro |

---

## Repo Layout

```
/home/biloi/Projects/HisabKora/
├── docs/           (both .docx spec files) ✅ done
├── android/        (Kotlin)
├── backend/        (Node + TS)
├── web/            (React + Vite)
├── infra/          (docker-compose.yml, render.yaml, vercel.json)
├── .agents/        (skills + agents)
├── .claude/        (settings)
├── README.md
└── .gitignore
```

---

## ECC Integration

### A. Harvest into `.agents/` (13 agents, 15 skills, 9 commands)

**Agents:** `kotlin-reviewer`, `kotlin-build-resolver`, `typescript-reviewer`,
`react-reviewer`, `planner`, `architect`, `tdd-guide`, `build-error-resolver`,
`security-reviewer`, `e2e-runner`, `doc-updater`, `database-reviewer`, `loop-operator`.

**Skills:** `orch-pipeline` (engine), `orch-build-mvp` (**primary flow**), `orch-add-feature`,
`orch-fix-defect`, `orch-refine-code`, `orch-change-feature`, `tdd-workflow`,
`coding-standards`, `api-design`, `backend-patterns`, `frontend-patterns`,
`security-review`, `e2e-testing`, `verification-loop`, `strategic-compact`.

**Commands:** `feature-dev`, `plan`, `code-review`, `build-fix`, `refactor-clean`,
`security-scan`, `skill-create`, `project-init`, `test-coverage`.

`.agents/` takes precedence. Orch-* skills compose the commands; don't invoke commands directly.

### B. New skills to author

| Skill | When |
|---|---|
| `harvest-from-ecc` | Day 1 — idempotent re-sync from ECC; appends to `.agents/CHANGELOG.md` |
| `hisabkora-context` | Day 1 — compact project summary; answers "what is HisabKora" without the docx |
| `android-mlkit-receipt` | Slice 2 — CameraX + ML Kit wrapper with merchant/date/total extractors |
| `sms-parser-template` | Slice 4 — stub + regex checklist for a new MFS/bank/telco sender |
| `sms-fixture-pack` | Slice 4 — sample SMSs from bKash/Nagad/Rocket/Upay + telco + utility for tests |
| `free-tier-deploy` | Slice 6 — one-command Render + Vercel + Neon deploy; env vars; `deploy.md` |
| `device-smoke-test` | Slice 6 — verify build on emulator + physical phone |

### C. New agents to author

| Agent | Purpose |
|---|---|
| `sms-parser-curator.md` | Reviews SMS parsers; checks coverage + OTP false-positives |
| `play-store-readiness.md` | Catalogs Play policy risk; suggests sideload-only variant |
| `bd-mfs-format-watch.md` | Tracks MFS format changes; opens issue + failing test |

### D. Tracking

- `.agents/CHANGELOG.md` — what was harvested, when, what was authored. Append-only.
- **Never write back to ECC.** Re-harvest only pulls changes.
- `.claude/settings.json` references `.agents/` paths so the repo is self-contained.

---

## Phases

| Phase | What | Output |
|---|---|---|
| 0 | Harvest ECC tooling | `.agents/` populated |
| 0 | Author `hisabkora-context` | project context |
| 1 | Run `orch-build-mvp` | slice plan, Gate 1 |
| 3 | Scaffold slice 1 | minimal Compose + Room |
| 4–6 | Slice 1 → commit | first end-to-end path |
| 4–6 | Slice 2 (OCR) → commit | receipts working |
| 4–6 | Slice 3 (backend + sync) → commit | cloud sync works |
| 4–6 | Slice 4 (SMS) → commit | sideload SMS capture |
| 4–6 | Slice 5 (web) → commit | dashboard live |
| 6 | `free-tier-deploy` | public URLs |
| Test | `docs/smoke-test.md` | green checklist |

---

## Verification (after slice 6)

1. `docker compose up` → `curl localhost:3000/health` → 200
2. `./gradlew assembleDebug` → APK produced
3. Offline: manual entry → visible in app and Room DB
4. OCR: upload `docs/sample-receipt.png` → merchant/date/total → confirm → saved
5. SMS (sideload): grant `RECEIVE_SMS` → crafted bKash SMS → parsed in <2s, TxnID + amount correct
6. Sync: log in → toggle sync → rows appear in Postgres
7. Web: log in at deployed URL → same rows → PDF export matches
8. Groups: 60/40 split → balances correct on Android
9. Deploy: Render + Vercel healthy 24h, APK on GitHub Releases
10. Repeat 1–8 on a physical phone (`docs/real-device-testing.md`)

---

## Risks

| Risk | Mitigation |
|---|---|
| Play rejection | Sideload-only variant + README |
| MFS format change | One parser per sender, isolated file, fixture-covered |
| Free tier sleeps | UptimeRobot ping or Railway; documented in `deploy.md` |
| ECC update breaks copy | `harvest-from-ecc` idempotent; authored skills never overwritten |
| Bangla/handwritten receipts | Out of scope; documented by `play-store-readiness` |

---

## Out of Scope

- Itemized receipt line items (spec §4.2 future scope)
- Handwritten Bangla receipts
- Production Play Store listing
- ML-based merchant categorization
- Bank-API integrations (don't exist for Bangladesh)

---

## Confirmed Decisions

- **Solo project** — no presentation, no team demo split.
- **Source control** — local `git init` now; GitHub remote added at deploy time.
- **Testing on emulator *and* physical phone** — emulator is the dev loop; sideload release
  APK for real-device SMS testing.
- `docs/smoke-test.md` + `docs/real-device-testing.md` replace the earlier demo script.

---

## Commit & Attribution Rules (hard constraint)

**No coding agent may ever appear as a co-author or contributor in this repository.**

- Commit messages contain **only** the human author's intent. No `Co-Authored-By:` trailer,
  no `Generated with` line, no agent name, no tool name.
- `.gitconfig` `user.name` / `user.email` resolve to the human owner only.
- No agent identity via `git shortlog`, `.mailmap`, or any equivalent.
- Harvested ECC agents and skills are **local tooling only** — they read, plan, review, and
  help write code, but never appear in authorship metadata.
- Applies to squashed/rewritten history too.

Rationale: the repository represents the human author's own work product. The agent pipeline
is an invisible implementation aid, not a participant in the project.