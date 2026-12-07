## Summary
<!-- Briefly describe what this PR fixes or adds -->

## Affected Modules
- [ ] Android (`android/`)
- [ ] Backend (`backend/`)
- [ ] Web (`web/`)
- [ ] Infrastructure / Docs (`infra/`, `docs/`)

## Verification Checklist
- [ ] Added or updated unit/integration tests covering the change
- [ ] `npm --prefix backend run typecheck && npm --prefix backend run lint` passes
- [ ] `node scripts/test-backend.mjs` passes (if backend changed)
- [ ] `npm --prefix web run typecheck && npm --prefix web run test && npm --prefix web run build` passes
- [ ] `./gradlew :app:testDebugUnitTest` passes (if Android changed)
- [ ] Confirmed no secrets, keystores, or `.env` files are staged
