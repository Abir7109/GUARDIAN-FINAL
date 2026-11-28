# Guardian AI — Deployment, Environment & Demo Guide

## 1. Environment Variables (`/backend/.env`)
Create `/backend/.env` from `/backend/.env.example` (Docker Compose reads this file; it is required):
- `APP_ENV`: `development` for local work, `production` for shared deployments. In production the API refuses to start with the default JWT secret, a placeholder/missing Fernet key, or a SQLite database.
- `DATABASE_URL`: Defaults to SQLite in local/test dev or PostgreSQL + pgvector (`postgresql+psycopg://guardian:guardian@postgres:5432/guardian_ai`) in Docker Compose.
- `REDIS_URL`: Redis connection URL (`redis://redis:6379/0`).
- `JWT_SECRET`: Random 32+ character secret for signing HS256 JWT tokens.
- `FIELD_ENCRYPTION_KEY`: Base64 URL-safe 32-byte Fernet key for server-side IMEI & trusted-contact phone encryption. Generate it with `python -c "from cryptography.fernet import Fernet; print(Fernet.generate_key().decode())"`.
- `BOOTSTRAP_ADMIN_EMAIL` / `BOOTSTRAP_ADMIN_PASSWORD` *(optional)*: Admin created on first startup. In production no admin is created unless this password is set; in development the documented demo account is used.
- `GROQ_API_KEY` *(optional)*: Primary LLM provider (`llama-3.3-70b-versatile`) for synthesis over verified RAG snippets.
- `GEMINI_API_KEY` *(optional)*: Secondary fallback LLM provider (`gemini-2.5-flash`).
  - If neither API key is configured, the backend automatically uses the deterministic grounded synthesis fallback (`deterministic_fallback`) so the app remains 100% functional.
- `ALLOWED_ORIGINS`: Comma-separated allowed origins (defaults to `http://localhost:3000,http://127.0.0.1:3000`).

> **Security Note:** Never commit `/backend/.env` or embed server LLM keys into Android `BuildConfig` or APK resources.

---

## 2. Database Migrations (Alembic)
```bash
alembic -c backend/alembic.ini upgrade head
```
The initial migration `001_initial_schema.py` creates all relational tables (`users`, `devices`, `incidents`, `incident_events`, `incident_evidence`, `checklist_items`, `trusted_contacts`, `contact_share_logs`, `emergency_resources`, `knowledge_documents`, `knowledge_chunks`, `sync_outbox_events`, `audit_logs`, `ai_interaction_logs`, `consent_records`, `ml_inference_logs`, `guard_devices`, `guard_events`, `guard_commands`). Migration `002_guard_live_location.py` adds Guard live-location fields and `report_drafts.source`.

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

---

## 4. Render Deployment (Backend + Dashboard)
The repository includes a Render Blueprint (`render.yaml`) that provisions:
- `guardian-postgres` (PostgreSQL)
- `guardian-api` (Docker, health check `/health`)
- `guardian-dashboard` (Docker, runtime `BACKEND_URL` proxy)

Steps:
1. Push this repository to GitHub, then in Render choose **New > Blueprint** and select the repo.
2. Set the secret env vars marked `sync: false`:
   - `FIELD_ENCRYPTION_KEY` — `python -c "from cryptography.fernet import Fernet; print(Fernet.generate_key().decode())"`
   - `BOOTSTRAP_ADMIN_PASSWORD` — a strong admin password (email defaults to `admin@guardianai.app`)
   - `GROQ_API_KEY` / `GEMINI_API_KEY` — optional; deterministic fallback is used when unset
3. Deploy. Open `https://guardian-dashboard-e7b6.onrender.com`; the root URL is the admin login.
4. If Render assigns different service names, update `ALLOWED_ORIGINS`, the dashboard `BACKEND_URL`, and the Android release URL to match.

Render free services sleep after inactivity, so the first request can take 30–60 seconds. The Android client uses 30s connect / 60s read timeouts to tolerate cold starts.

---

## 5. Android Release Build
Release builds are minified, resource-shrunk, signed, and point at HTTPS by default:
```bash
./gradlew :app:assembleRelease
```
- Keystore: place `my-upload-key.jks` in the repo root (gitignored) and add these to `local.properties`:
  ```properties
  guardian.keystore.path=E:/GUARDIAN/my-upload-key.jks
  guardian.keystore.storePassword=...
  guardian.keystore.keyAlias=upload
  guardian.keystore.keyPassword=...
  ```
- Backend URL: `guardian.backend.url.release` in `local.properties` (or `GUARDIAN_BACKEND_URL_RELEASE`) overrides the default `https://guardian-api-edy8.onrender.com`. Debug builds use `guardian.backend.url.debug` / `GUARDIAN_BACKEND_URL_DEBUG` (default `http://10.0.2.2:8000`).
- Verify: `apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk`
- Release network security permits HTTPS only; debug builds additionally permit cleartext to `10.0.2.2`, `localhost`, `127.0.0.1`, and `192.168.0.102`.

---

## 6. End-to-End Demo Flow
1. **Android Onboarding & Offline-First Entry:** Launch the app, choose `EN` or `বাংলা`, complete the 3-slide onboarding, and tap **Continue in Offline-First Mode** (or sign in against `http://10.0.2.2:8000`).
2. **Device Vault:** Open **Profile -> Device & Encrypted IMEI Vault**, save a Luhn-valid 15-digit IMEI (`356938035643809`), verifying it displays masked (`•••• •••• •••• 3809`).
3. **Emergency Workflow:** Open the highlighted **Emergency** tab, log a suspected theft or snatching, optionally capture consent-based GPS coordinates, and tap **Save Incident & Start Response**.
4. **XAI & Draft GD Export:** View the created incident's **GD Readiness & Explainable AI** score breakdown, attach an image via Android's zero-permission **Photo Picker**, preview `[DRAFT ONLY]` GD text, and export/share PDF.
5. **Bilingual Grounded AI:** Open **Guardian AI Assistant**, ask in Bangla (`"সিম কীভাবে ব্লক করব?"`) or English (`"What do I need for Online GD?"`) to see source-cited responses, plus verify out-of-scope refusal.
6. **Dashboard Review:** Sign into the Next.js Admin Dashboard (`http://localhost:3000`) as `admin@guardianai.app` to inspect analytics, review submitted incidents, audit logs, and manage knowledge base entries.
