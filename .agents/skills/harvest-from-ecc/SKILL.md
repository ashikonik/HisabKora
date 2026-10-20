---
name: harvest-from-ecc
description: Idempotent re-sync of agents, skills, and commands from the ECC repository into this project's .agents/ directory. Appends a line to .agents/CHANGELOG.md. Use when ECC is updated, when a needed agent or skill is missing from .agents/, or when explicitly asked to "re-harvest", "sync from ECC", or "pull ECC tooling".
---

# Harvest from ECC

Re-syncs this project's local agent tooling from the ECC repository
(`/home/biloi/Projects/ECC`) into `.agents/`.

**ECC is strictly read-only from this project.** Harvest only copies *out* of ECC.
Never write, edit, move, or delete anything inside `/home/biloi/Projects/ECC`.

## What gets harvested

The manifest below is the curated subset relevant to HisabKora's stack. It is
deliberately smaller than ECC's full inventory — ECC ships 65 agents and 200+ skills,
most for stacks this project doesn't use.

| Kind | ECC source | Destination | Names |
|------|------------|-------------|-------|
| Agent | `ECC/agents/<name>.md` | `.agents/agents/<name>.md` | 13 — see below |
| Command | `ECC/commands/<name>.md` | `.agents/commands/<name>.md` | 9 — see below |
| Skill | `ECC/skills/<name>/SKILL.md` | `.agents/skills/<name>/SKILL.md` | 15 — see below |

**Agents (13):** `kotlin-reviewer`, `kotlin-build-resolver`, `typescript-reviewer`,
`react-reviewer`, `planner`, `architect`, `tdd-guide`, `build-error-resolver`,
`security-reviewer`, `e2e-runner`, `doc-updater`, `database-reviewer`, `loop-operator`

**Commands (9):** `feature-dev`, `plan`, `code-review`, `build-fix`, `refactor-clean`,
`security-scan`, `skill-create`, `project-init`, `test-coverage`

**Skills (15):** `orch-pipeline`, `orch-build-mvp`, `orch-add-feature`, `orch-fix-defect`,
`orch-refine-code`, `orch-change-feature`, `tdd-workflow`, `coding-standards`, `api-design`,
`backend-patterns`, `frontend-patterns`, `security-review`, `e2e-testing`, `verification-loop`,
`strategic-compact`

**Slice 1 additions (2, added 2026-10-21):** `kotlin-coroutines-flows`,
`android-clean-architecture` — both bear directly on the Room + Compose data layer.

Harvest the extra two the same way (from `ECC/skills/<name>/SKILL.md`). Note that
`kotlin-testing` and `kotlin-patterns` also exist in ECC and are candidates if Slice 1's
TDD pass needs them; add them to this manifest when that happens rather than syncing
ECC wholesale.

## Procedure

1. **Verify ECC exists** at `/home/biloi/Projects/ECC`. If missing, stop and report — do not
   create it, do not fall back to guessing file contents.

2. **Show the diff.** For each manifest entry, compare the ECC source against the local
   copy. Report counts: `new`, `updated`, `unchanged`, `missing-in-ECC`. Do not copy
   anything without showing what will change first.

3. **Copy only what changed** — `new` and `updated` entries. `unchanged` are skipped.
   If an entry in the manifest is `missing-in-ECC`, leave the local copy alone and flag
   it; do not delete local files on the basis of an ECC-side absence.

4. **Never overwrite authored skills.** Skills authored for this project (not copied from
   ECC) live alongside harvested ones under `.agents/skills/`. The harvest only touches
   the 15 names in the manifest. If a manifest name has been locally modified, say so and
   ask before overwriting — authored work outranks ECC drift.

5a. **Known local adjustment.** `security-review/SKILL.md` is harvested from
   `ECC/skills/security-review/SKILL.md`, but its `FAIL` example lines
   (`const apiKey = "..."` / `const dbPassword = "..."`) trip the local pre-commit
   secret-scanner as a generic credential assignment. They are false positives —
   deliberately-bad teaching examples, not credentials. Locally the variable names are
   de-tokenized to `fakeKey` / `fakeDbSecret` and the values made obviously
   non-functional. If a re-sync restores the original names, re-apply this adjustment
   before committing. Note the scanner matches on assignment *shape* (`keyword = "long
   string"`), so changing only the value does not clear it — the variable name is what
   must change.

5. **Append to the changelog.** Add one dated entry to `.agents/CHANGELOG.md` recording the
   date, the counts from step 2, and any flagged anomalies. The changelog is append-only —
   never rewrite or reorder past entries.

6. **Verify.** Re-run the manifest check and confirm the local tree matches ECC for every
   `new`/`updated` entry. Report a one-line summary.

## Idempotency

Re-running with no ECC changes must be a no-op that reports `unchanged` across the board
and does not append a duplicate changelog entry with no content. The changelog step is the
only place that writes, and it should be skipped entirely when nothing changed.

## Adding to the manifest

When the project needs an agent or skill ECC has but the manifest lacks (for example
`kotlin-coroutines-flows` for Slice 1, or `android-clean-architecture`), add it to the
relevant table above as part of the same harvest, then copy it. Keep the manifest curated —
don't sync ECC wholesale.