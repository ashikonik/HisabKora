---
name: hisabkora-context
description: Compact project summary for HisabKora (Bangla personal-finance tracker). Use when a new session asks "what is this project?", when an agent needs the stack, slice order, naming, or critical constraints, or when the long spec / plan is too much to read. Loads from this file, not from the .docx spec.
---

# HisabKora — Project Context

## One-paragraph pitch

**HisabKora (হিসাবকরা)** — Bengali for "keep the accounts / do the accounting". An
Android app + web dashboard that auto-tracks personal income and expenses from financial
SMS (bKash, Nagad, Rocket, Upay, banks, telcos, utilities), receipt OCR, budgeting,
reporting, and shared expense groups.

Originally specified as **"Taka Track"** for East West University CSE495. Renamed to
HisabKora for the open-source / production build — the original `.docx` specs are kept
under `docs/` unchanged for historical accuracy.

## Stack at a glance

- **Android:** Kotlin · Compose · Hilt · Room · ML Kit Text Recognition v2 · CameraX ·
  WorkManager · Retrofit
- **Backend:** Node.js · TypeScript · Fastify · Drizzle ORM · Postgres · JWT auth
- **Web:** React · Vite · TanStack Query · Recharts · Tailwind · jspdf · exceljs
- **Local:** Docker Compose (postgres + api + web), emulator → `10.0.2.2:3000`
- **Cloud:** Render (API) · Vercel (web) · Neon (Postgres) · GitHub Releases (APK)
- **Tests:** JUnit + Mockk · Vitest + Supertest · Playwright · Maestro

## Slice order

| # | Slice | Path it proves |
|---|-------|----------------|
| 1 | **Manual entry** — Compose UI → Room insert → dashboard list | Android → Data → UI |
| 2 | **Receipt OCR** — CameraX → ML Kit → regex merchant/date/total → Room → dashboard | Always-works track |
| 3 | **Backend + sync** — API → Android sync worker → Postgres | Offline-first |
| 4 | **SMS auto-capture** — `SmsReceiver` → parser registry → Room → user confirm | Sideload-only variant |
| 5 | **Web dashboard** — login, transactions, charts, PDF/Excel export, groups | Desktop view |
| 6 | **Deploy** — Render + Vercel + Neon + GitHub Releases + `deploy.md` | Public URLs |

## Hard constraints — always carry these

1. **SMS auto-capture is sideload-only.** `READ_SMS` / `RECEIVE_SMS` are Play-Store
   restricted. The Play Store build relies on receipt OCR + manual entry only. The SMS
   flavour ships exclusively via GitHub Releases. Documented in `README.md` and validated
   by `play-store-readiness` agent when it's authored.

2. **No agent attribution in this repo.** No `Co-Authored-By:` trailers, no `Generated
   with` lines, no agent names in commit messages or `.mailmap`. The global git config
   resolves to the human owner only. Applies to squashed/rewritten history too. Local
   agent tooling under `.agents/` is invisible implementation aid, never authorship.

3. **ECC is read-only.** Harvest into `.agents/` (use the `harvest-from-ecc` skill). Never
   write back to `/home/biloi/Projects/ECC`. Re-harvest pulls changes in; ECC drift never
   flows the other way.

4. **Build locally *and* deploy free tier.** Docker Compose is the dev loop; Render +
   Vercel + Neon is the cloud path. Both must work end-to-end.

5. **Naming.** Project is HisabKora everywhere: `com.hisabkora`, `com.hisabkora.app`
   (`applicationId`), brand "HisabKora". Backend route prefix is `/api/hisabkora`.

## ECC tooling — what's local under `.agents/`

- 13 agents (Kotlin/Android + TS/React + planning + review)
- 15 skills (`orch-*` pipeline drivers + `tdd-workflow`, `coding-standards`, `api-design`,
  `backend-patterns`, `frontend-patterns`, `security-review`, `e2e-testing`,
  `verification-loop`, `strategic-compact`)
- 9 commands (project + feature workflows: `feature-dev`, `plan`, `code-review`,
  `build-fix`, `refactor-clean`, `security-scan`, `skill-create`, `project-init`,
  `test-coverage`)

Two authored skills live alongside the harvested set:
`harvest-from-ecc` (idempotent re-sync from ECC) and this one, `hisabkora-context`. They
must never be overwritten by a harvest — authored work outranks ECC drift.

## Verification gates after Slice 6

1. `docker compose up` → `curl localhost:3000/health` → 200
2. `./gradlew assembleDebug` → APK produced
3. Offline: manual entry → visible in app and Room
4. OCR: sample receipt → merchant/date/total → confirm → saved
5. SMS sideload: `RECEIVE_SMS` granted → bKash SMS → parsed in <2s, TxnID + amount correct
6. Sync: log in → toggle sync → rows reach Postgres
7. Web: deployed URL → same rows → PDF export matches
8. Groups: 60/40 split → balances correct on Android
9. 24h post-deploy: Render + Vercel + Neon healthy, APK on GitHub Releases
10. Same flow on a physical phone (`docs/real-device-testing.md`)

## What's out of scope

Itemized receipt line items · handwritten Bangla receipts · production Play Store
listing · ML-based merchant categorization · bank-API integrations (none exist for BD).

## Where the long-form lives

- `docs/PLAN.md` — full plan, slice order, risk table, verification gates
- `docs/Taka_Track_Project_Overview_final.docx` — original CSE495 spec (keep as-is)
- `docs/Taka_Track_Project_Overview.docx` — earlier draft (keep as-is)
- `README.md` — repo orientation for a new human contributor
- `docs/PLAN.md` and the canonical `/home/biloi/.puku-cli/plans/hidden-swimming-hollerith.md`
  contain the same plan; the latter is the launcher's read-only copy.