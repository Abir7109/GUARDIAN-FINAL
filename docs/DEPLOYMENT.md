# Guardian AI — Deployment, Environment & Demo Guide

## 1. Environment Variables (`/backend/.env`)
Create `/backend/.env` from `/backend/.env.example` (Docker Compose reads this file; it is required):
- `APP_ENV`: `development` for local work, `production` for shared deployments. In production the API refuses to start with the default JWT secret, a placeholder/missing Fernet key, or a SQLite database.
- `DATABASE_URL`: Defaults to SQLite in local/test dev or PostgreSQL + pgvector (`postgresql+psycopg://guardian:guardian@postgres:5432/guardian_ai`) in Docker Compose. Production uses an external Neon PostgreSQL connection string (`postgresql://...` is automatically normalized to `postgresql+psycopg://`; `sslmode=require` and `channel_binding=require` are preserved).
- `REDIS_URL`: Redis connection URL (`redis://redis:6379/0`).
- `JWT_SECRET`: Random 32+ character secret for signing HS256 JWT tokens.
- `FIELD_ENCRYPTION_KEY`: Base64 URL-safe 32-byte Fernet key for server-side IMEI & trusted-contact phone encryption. Generate it with `python -c "from cryptography.fernet import Fernet; print(Fernet.generate_key().decode())"`.
- `BOOTSTRAP_ADMIN_EMAIL` / `BOOTSTRAP_ADMIN_PASSWORD` *(optional)*: Admin created on first startup. In production no admin is created unless this password is set; in development the documented demo account is used.
- `GROQ_API_KEY` *(optional)*: Primary LLM provider (`llama-3.3-70b-versatile`) for synthesis over verified RAG snippets.
- `GEMINI_API_KEY` *(optional)*: Secondary fallback LLM provider (`gemini-2.5-flash`).
  - If neither API key is configured, the backend automatically uses the deterministic grounded synthesis fallback (`deterministic_fallback`) so the app remains 100% functional.
- `ALLOWED_ORIGINS`: Comma-separated allowed origins (defaults to `http://localhost:3000,http://127.0.0.1:3000`).
- `GUARD_LOG_INGEST_KEY`: Shared key for Android tester log uploads (`X-Guard-Log-Key`). Defaults to `guardian-tester-logs`; the APK must be built with the same value (`guardian.log.key` / `GUARDIAN_LOG_KEY`).
- `DEVICE_LOG_DIR` *(optional)*: Directory for daily JSONL copies of tester logs (default `backend/logs/device-logs`; Render uses `/tmp/guardian-device-logs`).
- `DEVICE_LOG_RETENTION_DAYS` *(optional)*: Days to keep JSONL copies (default `14`).
- `UNINSTALL_PRESENCE_CHECK_HOURS` *(optional)*: How often the backend sends a silent FCM presence check to installed devices to detect invalid/unregistered tokens (default `6`).
- `UNINSTALL_SILENCE_HOURS` *(optional)*: Hours without heartbeat/location telemetry before a device is flagged as possibly uninstalled (default `24`).
- `UNINSTALL_WATCH_TICK_SECONDS` *(optional)*: Background uninstall-watch interval in seconds (default `300`, minimum `60`).
- `UNINSTALL_WATCH_STARTUP_GRACE_SECONDS` *(optional)*: Delay before silence scanning after a backend start to avoid false positives after Render sleep (default `1200`, capped at `21600`). Presence checks still run immediately.

> **Security Note:** Never commit `/backend/.env` or embed server LLM keys into Android `BuildConfig` or APK resources.

---

## 2. Database Migrations (Alembic)
```bash
alembic -c backend/alembic.ini upgrade head
```
The initial migration `001_initial_schema.py` creates all relational tables (`users`, `devices`, `incidents`, `incident_events`, `incident_evidence`, `checklist_items`, `trusted_contacts`, `contact_share_logs`, `emergency_resources`, `knowledge_documents`, `knowledge_chunks`, `sync_outbox_events`, `audit_logs`, `ai_interaction_logs`, `consent_records`, `ml_inference_logs`, `guard_devices`, `guard_events`, `guard_commands`). Migration `002_guard_live_location.py` adds Guard live-location fields and `report_drafts.source`. Migration `003_tenant_scoped_idempotency.py` replaces the legacy global unique indexes on `client_incident_id` / `client_event_id` with tenant-scoped composite indexes (per user, per incident, or per Guard device). Migration `004_device_diagnostics.py` adds the `device_logs` table and its indexes; it is idempotent because `001` creates all current model tables via `Base.metadata.create_all()`. Migration `026_guard_uninstall_watch.py` adds nullable `uninstall_suspected_at` and `uninstall_suspected_reason` columns to `guard_devices` for the backend uninstall-watch alerts (revises `025_seed_app_release_1611`). Migration `027_seed_app_release_1612.py` activates Android `1.6.12` / version code 21 with `min_supported_version_code = 21` and `push_pending = true`, deactivating older Android releases (revises `026_guard_uninstall_watch`). Migration `028_seed_app_release_1613.py` activates Android `1.6.13` / version code 22 as a force update, migration `029_seed_app_release_1614.py` activates Android `1.6.14` / version code 23 as a force update (`min_supported_version_code = 23`, `push_pending = true`), migration `030_seed_app_release_1615.py` activates Android `1.6.15` / version code 24 as a force update (`min_supported_version_code = 24`, `push_pending = true`), deactivating older Android releases; migration `031_guard_presence_tracking.py` adds `guard_devices.last_presence_at` for the backend dark-device watch; and migration `032_seed_app_release_1616.py` activates Android `1.6.16` / version code 25 as a force update (`min_supported_version_code = 25`, `push_pending = true`), deactivating older Android releases.

On FastAPI startup, `seed_initial_data()` idempotently loads `/knowledge_base/processed/verified_documents.json`, verified Bangladesh emergency resources, and (when a bootstrap password is configured) an administrator account. Development/test environments fall back to the documented demo account (`admin@guardianai.app`); production creates no admin unless `BOOTSTRAP_ADMIN_PASSWORD` is set, and refuses to start with insecure secrets.

---

## 3. Docker Compose Stack
```bash
docker compose up --build -d
```
Services started:
- `postgres` (`pgvector/pgvector:pg16`, port `5432`)
- `redis` (`redis:7-alpine`, port `6379`)
- `backend` (`http://localhost:8000`) via `/infrastructure/docker/backend.Dockerfile`
- `dashboard` (`http://localhost:3000`) via `/infrastructure/docker/dashboard.Dockerfile`. The browser calls the same-origin proxy `/api/backend/*`; the container reaches the API through the runtime `BACKEND_URL` env var (`http://backend:8000/api/v1` in Compose). No rebuild is needed when the API URL changes.

> **Dashboard dev credentials:** `dashboard/.env.local` may contain `NEXT_PUBLIC_DEV_AUTO_LOGIN` plus `NEXT_PUBLIC_DEV_ADMIN_EMAIL` / `NEXT_PUBLIC_DEV_ADMIN_PASSWORD` for local development. `.env.local` is excluded from Docker build contexts via `.dockerignore` and must never be set in production; production sign-in uses the seeded admin account.

---

## 4. Render Deployment (Backend + Dashboard) with Neon PostgreSQL
Render's free PostgreSQL expires **30 days after creation** (inaccessible after expiry, and deleted after a 14-day grace period unless upgraded), so production must not use it. The repository's Render Blueprint (`render.yaml`) provisions only:
- `guardian-api` (Docker, health check `/health`)
- `guardian-dashboard` (Docker, runtime `BACKEND_URL` proxy)

Both database URLs are external **Neon PostgreSQL** connection strings set in the Render dashboard (`sync: false` in the Blueprint): `DATABASE_URL` is the **pooled** URL used by the running API, and `DATABASE_URL_UNPOOLED` is the **direct** URL used only by Alembic migrations.

### Neon setup (free, no expiry)
Neon's Free plan has no time limit and requires no credit card. Quotas (checked December 2026): 1 GB storage per project, 100 CU-hours compute per project per month, 5 GB egress per project per month, 6-hour instant restore, and one manual snapshot. Compute scales to zero after 5 minutes idle and resumes on the next query; projects are **not** paused for inactivity. If the monthly compute or egress allowance is exhausted, compute suspends until the next billing cycle without deleting data.

1. Create a free project at `https://console.neon.tech` (project name e.g. `guardian-ai`; choose the AWS `ap-southeast-1` Singapore region to match Render).
2. In **Connect**, leave **Connection pooling ON** and copy the **pooled** connection string (hostname ends in `-pooler`) as `DATABASE_URL`. Then turn pooling OFF and copy the **direct** connection string (same hostname without `-pooler`) as `DATABASE_URL_UNPOOLED`. Both look like `postgresql://user:password@ep-xxx...neon.tech/neondb?sslmode=require&channel_binding=require`. The app uses Neon's PgBouncer pooler at runtime so idle connections do not keep the compute running; Alembic uses the direct URL as Neon recommends for schema changes. The backend automatically converts `postgresql://` / `postgres://` to `postgresql+psycopg://`.
3. In Render, open `guardian-api` → **Environment** → set `DATABASE_URL` to the pooled URL and `DATABASE_URL_UNPOOLED` to the direct URL (do not commit either), then save/redeploy.
4. On startup the Docker command runs `alembic -c backend/alembic.ini upgrade head` using `DATABASE_URL_UNPOOLED`, then uvicorn serves the API using `DATABASE_URL`, and FastAPI runs `seed_initial_data()`. A fresh Neon database gets the full schema, seeded app releases (including 1.6.16), emergency resources, and the admin account from `BOOTSTRAP_ADMIN_EMAIL` / `BOOTSTRAP_ADMIN_PASSWORD` when that password is set. Existing users, devices, incidents, and logs from the old Render database do not carry over; Android 1.6.10 was the required update that forces every existing device to clear its old session and sign in again online with a database-migration notice, Android 1.6.11 was the live-map location-consent sync hotfix, Android 1.6.12 was the required power-shield hardening and chat-trigger SMS-safety update, Android 1.6.13 was the required hardware-key chord, Device Owner lock-task, and immediate boot-restore hardening update, Android 1.6.14 was the required armed power-menu, shutdown, SIM-swap, and USB data guard update, Android 1.6.15 was the required Xiaomi / HyperOS power-menu detection and dismissal fix for 1.6.14 and older, and Android 1.6.16 is the required armed forced-shutdown intrusion photo/location alert update plus the New Year 2027 gift card for 1.6.15 and older.
5. Verify `https://guardian-api-edy8.onrender.com/health` returns 200 and `/api/v1/app/version?platform=android&version_code=24` reports 1.6.16 with `force_update = true` and `min_supported_version_code = 25`; upload `/apk/guardian-ai-v1.6.16.apk` to the website host and verify it returns 200 with 51,840,637 bytes and SHA-256 `8f6882e64960d33f768f9713e78382493968f469190df15b52949c931c096d66` (migration `032_seed_app_release_1616.py`) before deploying the backend. Verify Alembic is at `032_seed_app_release_1616`, the active release has `push_pending = false` and `push_announced_at` populated after startup broadcast, and older Android releases are inactive. For the uninstall-watch backend, after the first watch tick with FCM configured, `app_config` should contain `internal_uninstall_presence_last_run_at`; uninstall alerts appear in the admin alert feed and Guard Devices as best-effort notices with user contact details. For the dark-device watch, after arming a 1.6.16 device and confirming `guard_devices.last_presence_at` updates (about every 45 seconds armed, 15 seconds in lockdown), power it off and verify a `shutdown_detected` alert, emergency-contact SMS with photo/location, and a Guard live-map `shutdown_alerts` entry appear after roughly 150 seconds armed (70 seconds in lockdown), once per 30-minute cooldown.

Neon Free has no daily automated backups. Before risky changes, create a manual snapshot in Neon or run `pg_dump` against the direct connection string and keep the dump off-platform.

### Recovering data from the expired Render PostgreSQL
- **Still within the 14-day grace period:** In Render, upgrade the expired `guardian-postgres` instance to a paid compute plan (billed hourly, cancel promptly), then create an export from its **Recovery** page or run `pg_dump` against its external connection URL. Restore that dump into the Neon database, switch `DATABASE_URL`, verify the API, then delete the paid Render database.
- **Past the 14-day grace period:** Render has already deleted the database and its data; Render free databases have no backups. Only data you previously exported locally or in the app can be recovered. A fresh Neon database created by migrations is then the only path.

### Render Blueprint steps
1. Push this repository to GitHub, then in Render choose **New > Blueprint** (or sync the existing Blueprint) and select the repo. If an old Render Postgres service still has data you need, export it **before** syncing the Blueprint.
2. Set the secret env vars marked `sync: false`:
   - `DATABASE_URL` — Neon pooled connection string from above
   - `DATABASE_URL_UNPOOLED` — Neon direct connection string from above
   - `FIELD_ENCRYPTION_KEY` — `python -c "from cryptography.fernet import Fernet; print(Fernet.generate_key().decode())"`
   - `BOOTSTRAP_ADMIN_PASSWORD` — a strong admin password (email defaults to `admin@guardianai.app`)
   - `GROQ_API_KEY` / `GEMINI_API_KEY` — optional; deterministic fallback is used when unset
   - `TEXTBEE_API_KEY` — required for live emergency SMS via TextBee
3. Deploy. Open `https://guardian-dashboard-e7b6.onrender.com`; the root URL is the admin login.
4. If Render assigns different service names, update `ALLOWED_ORIGINS`, the dashboard `BACKEND_URL`, and the Android release URL to match.

`guardian-api` and `guardian-dashboard` are still on Render's free web-service plan and sleep after inactivity, so the first request can take 30–60 seconds. The Android client uses 30s connect / 60s read timeouts to tolerate cold starts; pooled app connections are recycled every 5 minutes and pre-pinged to survive Neon scale-to-zero.

---

## 5. Android Release Build
Release builds are minified, resource-shrunk, signed, and point at HTTPS by default:
```bash
./gradlew :app:assembleRelease
```
- Keystore: place `my-upload-key.jks` in the repo root (gitignored) and add these to `local.properties`:
  ```properties
  guardian.keystore.path=path/to/my-upload-key.jks
  guardian.keystore.storePassword=...
  guardian.keystore.keyAlias=upload
  guardian.keystore.keyPassword=...
  ```
- Backend URL: `guardian.backend.url.release` in `local.properties` (or `GUARDIAN_BACKEND_URL_RELEASE`) overrides the default `https://guardian-api-edy8.onrender.com`. **Release builds must point at a stable HTTPS origin (Render):** `app/build.gradle.kts` fails the build if the release URL contains `ngrok` or is not HTTPS, because delivered intruder-photo links inherit this host and a dev tunnel hostname rotates/goes offline (`ERR_NGROK_3200`). Debug builds use `guardian.backend.url.debug` / `GUARDIAN_BACKEND_URL_DEBUG` (default `http://10.0.2.2:8000`).
- Tester diagnostics key: `guardian.log.key` in `local.properties` (or `GUARDIAN_LOG_KEY`) overrides the default `guardian-tester-logs`; it must match the backend `GUARD_LOG_INGEST_KEY`.
- Session tokens: access and refresh tokens are encrypted with an Android Keystore AES-256-GCM key before being written to DataStore; legacy plaintext values are migrated on app start. Encryption fails closed (no plaintext fallback) if the Keystore is unavailable. An OkHttp `Authenticator` refreshes the access token on `401` using `POST /api/v1/auth/refresh` and persists the rotated tokens.
- Verify: `apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk`
- Release network security permits HTTPS only; debug builds additionally permit cleartext to `10.0.2.2`, `localhost`, `127.0.0.1`, and `192.168.0.102`.

---

## 6. Local Laptop Log Stack (Tester Diagnostics)
For hackathon testing, the backend can run on the team laptop instead of Render so tester logs are written locally.
1. One-time DB setup: `python -m alembic -c backend/alembic.ini upgrade head`
2. Start everything (backend on 8000, ngrok on 4040, dashboard on 3000):
   `powershell -NoProfile -ExecutionPolicy Bypass -File scripts\start-guardian-stack.ps1`
   - Process logs: `backend\logs\backend.*.log`, `ngrok.*.log`, `dashboard.*.log`, `stack.log`
   - Device logs: `backend\logs\device-logs\*.jsonl` and `backend\guardian_ai.db` (`device_logs` table)
3. Debug builds only: point `guardian.backend.url.debug` in `local.properties` at the tunnel HTTPS URL (no trailing slash, no `/api/v1`). **Never point `guardian.backend.url.release` at ngrok** — release builds must ship the Render URL so photo links stay valid for users (the Gradle guard rejects tunnel hosts). The app's `guardian.log.key` must match `GUARD_LOG_INGEST_KEY` (default `guardian-tester-logs`).
4. Dashboard: keep `BACKEND_URL=http://127.0.0.1:8000/api/v1` in `dashboard/.env.local`, then open `http://localhost:3000` and use **Tester Logs**.
5. Auto-start: `GuardianLocalStack.vbs` in the user's Startup folder runs the script at logon; the scheduled task `Guardian Local Stack` re-runs it every 5 minutes as a watchdog.
6. Stable URL: put the ngrok static domain in `scripts/ngrok-domain.txt` (gitignored); the script passes `--url https://<domain>`. Without a static domain, ngrok assigns a random URL on each restart and the APK must be rebuilt.
7. Inspect logs: open the dashboard tab, read the SQLite/JSONL files above, or call `GET /api/v1/diagnostics/logs` with an admin bearer token.

---

## 7. End-to-End Demo Flow
1. **Android Onboarding & Offline-First Entry:** Launch the app, choose `EN` or `বাংলা`, complete the 3-slide onboarding, and tap **Continue in Offline-First Mode** (or sign in against `http://10.0.2.2:8000`).
2. **Device Vault:** Open **Profile -> Device & Encrypted IMEI Vault**, save a Luhn-valid 15-digit IMEI (`356938035643809`), verifying it displays masked (`•••• •••• •••• 3809`).
3. **Emergency Workflow:** Open the highlighted **Emergency** tab, log a suspected theft or snatching, optionally capture consent-based GPS coordinates, and confirm. The app saves the incident locally, immediately builds a prefilled `[DRAFT ONLY]` GD, and — when online — pushes the incident, device name, and draft to the admin case-file queue in one direct sync attempt.
4. **XAI & Draft GD Export:** Open the created incident from Home or Activity, review the **AI Action Plan** (critical SIM/MFS/lock steps with timeframes), the **GD Readiness & Explainable AI** score breakdown, attach an image via Android's zero-permission **Photo Picker**, preview the GD text, and export/share PDF.
5. **Bilingual Grounded AI:** Open the **Assistant** tab (now a first-class navigation tab), ask in Bangla (`"সিম কীভাবে ব্লক করব?"`) or English (`"What do I need for Online GD?"`) to see source-cited responses and incident-aware next steps, plus verify out-of-scope refusal.
6. **Dashboard Police Filing:** Sign into the Next.js Admin Dashboard (`http://localhost:3000`) as `admin@guardianai.app`, open **Case files**, select the incident, then use **Copy GD**, **Download PDF**, or **Online GD** (`https://gd.police.gov.bd/`) with the filing checklist (NID, invoice, IMEI, receipt) to help the owner file at the nearest station.
