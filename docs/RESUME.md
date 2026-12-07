# Resume / Architecture Notes — HisabKora

All WBS Epics (`1.0–6.0`) are implemented in a single unified Android app (combining Camera OCR scanning + SMS capture/inbox loading), Fastify/Postgres backend, and React web dashboard with zero external SaaS or new library dependencies.

## Key Implementation Notes

- **Money & Schema:** Signed minor units (`paisa`, `Long` in Kotlin / `bigint` in Postgres), Room `v4` (`transactions`, `sync_state`, `merchant_category_rules`, `pending_sms_reviews`) with non-destructive migrations (`1->2->3->4`).
- **Unified Android Capabilities & Past Version History:**
  - Current `HEAD` ships both CameraX/ML Kit OCR and `DeviceSmsModule` + `SmsBroadcastReceiver` (`RECEIVE_SMS`, `READ_SMS`, `CAMERA`, `INTERNET`, `ACCESS_NETWORK_STATE`) in one app (`com.hisabkora.app`).
  - The prior dual-flavor split (`standard` vs `sideload`) is preserved untouched in git history at tag `v1.0-dual-flavor`.
- **Zero-Dependency File Formats:**
  - Android exports: pure-Kotlin multi-page PDF 1.4 (`PdfReportGenerator`) and OOXML `.xlsx` via `ZipOutputStream` (`XlsxExportGenerator`), shared via `FileProvider` (`cache/exports/`).
  - Web exports: pure TypeScript PDF 1.4 (`web/src/lib/exportPdf.ts`) and OOXML ZIP Store `.xlsx` (`web/src/lib/exportXlsx.ts`).
- **WhatsApp-Style Encrypted Backup & Google Drive (`appDataFolder`):**
  - `BackupArchiveCodec`: PBKDF2WithHmacSHA256 + AES-256-GCM + SHA-256 integrity digest.
  - `DriveAppDataClient`: OkHttp REST v3 client targeting `spaces=appDataFolder` + PKCE OAuth (`GoogleDriveOAuthHelper`, `OAuthPendingCodeStore`), configurable either in-app (`BackupPreferences` `customDriveClientId`) or at build time (`android/local.properties` `hisabkora.googleDriveClientId`).
  - `BackupWorker`: WorkManager periodic sync (`Daily` / `Weekly` + Wi-Fi-only constraint), plus local `.hkbak` export/import fallback via SAF (users can also choose Drive inside Android's system file picker with zero Cloud setup).
  - *Future Development:* Google Cloud Console OAuth Client setup is currently left unconfigured (`hisabkora.googleDriveClientId=` blank); see [docs/google-drive-setup.md](google-drive-setup.md) for the exact package IDs, SHA-1s, and optional future migration to Play Services `AuthorizationClient` for an in-app native Google account chooser sheet.
- **Offline Account Recovery:**
  - One-time `HKRC-...` recovery codes generated on registration (`scrypt`-hashed in `users.recovery_code_hash`), password reset with automatic recovery-code rotation, authenticated password change & code regeneration.
- **Low-Memory Host Tuning (`7.6 GiB` RAM, `0` swap):**
  - `android/gradle.properties` sets `-Xmx1280m -XX:MaxMetaspaceSize=512m` and `--no-daemon`; unit tests run with `maxHeapSize = "320m"`. Run builds and tests with `--offline --no-daemon --max-workers=1`.
- **Pre-commit Secret Scanner:**
  - Keep test fixtures free of `secret|password|token = '...'` (`>= 12` chars) literal assignments; store local DB/JWT secrets in gitignored `infra/.env` and signing/Drive secrets in gitignored `android/local.properties`.

## Local Setup & Docs

- Google Drive OAuth & `appDataFolder` walkthrough: [docs/google-drive-setup.md](google-drive-setup.md)
- Pixel 7 Pro / USB ADB testing & verification checklist: [docs/real-device-testing.md](real-device-testing.md)
- Self-hosted Docker stack config template: [infra/.env.example](../infra/.env.example)
