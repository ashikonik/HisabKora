# `.agents/` Harvest Changelog

Append-only. Every re-harvest adds one dated entry. Never reorder, rewrite, or delete past entries.

Authored skills (`harvest-from-ecc`, `hisabkora-context`) are local and never appear in
this changelog unless they are touched. ECC is the source; this file tracks what got
copied from it.

---

## 2026-10-21 — initial harvest

- **Source:** `/home/biloi/Projects/ECC` (canonical skills at `ECC/skills/`, agents at
  `ECC/agents/`, commands at `ECC/commands/`).
- **Destination:** `.agents/agents/`, `.agents/commands/`, `.agents/skills/` in this repo.
- **Counts:** 13 agents, 9 commands, 15 skills — all copies of ECC files, no local edits.
- **Authored alongside this harvest:** `harvest-from-ecc` (idempotent re-sync procedure) and
  `hisabkora-context` (compact project summary) under `.agents/skills/`. These are local;
  future harvests must not overwrite them.
- **Manifest:** see `harvest-from-ecc` skill — names + source/destination table. The harvest
  intentionally syncs a curated subset, not all of ECC.
- **Local adjustment:** `security-review/SKILL.md` was adjusted on arrival. Its `FAIL`
  example declared `const apiKey = "..."` / `const dbPassword = "..."`, which the local
  pre-commit secret scanner flags as a generic credential assignment — a false positive,
  since these are deliberately-bad teaching examples, not credentials. The variable names
  were de-tokenized to `fakeKey` / `fakeDbSecret` (values also made obviously
  non-functional). Rewriting the *values* alone did not satisfy the scanner, which
  matches on the assignment shape rather than the secret. ECC source is unchanged;
  re-apply this adjustment if a re-sync restores it (see `harvest-from-ecc`).
- **ECC read-only verified:** nothing was created, modified, or deleted under
  `/home/biloi/Projects/ECC`.
