# Deployment checklist: Render staging (backend, frontend) + MongoDB Atlas

Status: infrastructure files exist; nothing has been deployed and no Render or Atlas resource has been created. "(verified)" = read from the vendor's official page on 2026-12-09; "(unverified)" = from memory, check the vendor's page before relying on it.

## What was verified locally and what was not
- Verified: the backend jar builds exactly as the Dockerfile builds it (`./mvnw -Dmaven.test.skip=true package`); the `prod` profile refuses to start without `MONGODB_URI`, `JWT_SECRET` (32+ characters) or `CORS_ALLOWED_ORIGINS`; with them it listens on 10000 (the default `PORT`) and `/api/health` reports MongoDB UP against Atlas; the production frontend bundle, served with the exact headers and SPA rewrite from `render.yaml`, passes the full 23-step browser scenario with no CSP violations; inline scripts and calls to other origins are blocked by the CSP.
- **Not verified: the Docker image itself** (Docker is not installed on the development machine), the real Render behaviour of `render.yaml` (headers, rewrite, Blueprint syntax) and graceful shutdown on SIGTERM. Check these on the first staging deploy.

## Backend: Render Web Service (Docker)
| Setting | Value |
|---|---|
| Language / Runtime | Docker |
| Repository root | the backend repository (`Dockerfile` in the root) |
| Dockerfile path / context | `./Dockerfile` / `.` |
| Build / start command | none: the image builds with Maven and starts with `java -jar` (exec form, so SIGTERM reaches the JVM for graceful shutdown) |
| Health check path | `/api/health` (public; returns `status` and `mongodb` only) |
| Instance type | Free for a first look (sleeps after 15 min idle, about 1 min to wake, 0.1 CPU, 512 MB, 750 h/month; verified) or Starter (always on, about 7 USD/month, unverified). A JVM on 0.1 CPU starts slowly: watch the first deploy |
| Region | the one closest to the Atlas cluster |

Image: build stage `eclipse-temurin:21-jdk` (Java 21 as in `pom.xml`), runtime stage `eclipse-temurin:21-jre-alpine`, non-root user, `SPRING_PROFILES_ACTIVE=prod`, `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -Xss512k` (override in the dashboard if needed). `.dockerignore` keeps `.env*`, credentials, keys, `.git`, IDE files, `target`, `docs` and `src/test` out of the build context.

Local image test (needs Docker): `docker build -t finance-manager-backend .` then
`docker run --rm -p 10000:10000 -e MONGODB_URI=... -e JWT_SECRET=... -e CORS_ALLOWED_ORIGINS=http://localhost:5173 finance-manager-backend`, and open `http://localhost:10000/api/health`.

### Backend environment variables (Render dashboard > Environment; never in Git)
| Variable | Required | Value |
|---|---|---|
| `MONGODB_URI` | yes (secret) | Atlas SRV string of a dedicated user with readWrite on the staging database only. If it is missing the app stops with "connection string is invalid" |
| `JWT_SECRET` | yes (secret) | 32+ random characters (Render can generate one, or `openssl rand -base64 48`). If missing or short the app stops with "JWT_SECRET must be at least 32 characters". Keep it stable: changing it signs everyone out |
| `CORS_ALLOWED_ORIGINS` | yes | exactly the frontend origin, e.g. `https://finance-manager-frontend.onrender.com` (no path, no trailing slash, no wildcard); several origins comma-separated. If missing the app stops with "Could not resolve placeholder 'CORS_ALLOWED_ORIGINS'" |
| `SPRING_MONGODB_DATABASE` | recommended | staging database name, e.g. `finance_manager_staging` (default `finance_manager`) |
| `APP_TIMEZONE` | optional | `Asia/Kolkata` (default); must equal the frontend's `VITE_APP_TIMEZONE` |
| `PORT` | set by Render | do not set; the profile uses `${PORT:10000}` |
| `JAVA_TOOL_OPTIONS` | optional | replaces the JVM flags above |

The production profile (`src/main/resources/application-prod.properties`) also sets graceful shutdown (20 s), forwarded-header handling for Render's TLS proxy, health-only actuator without details, no error details or HTML error page, INFO logging.

## Frontend: Render Static Site
| Setting | Value |
|---|---|
| Repository root | the frontend repository |
| Build command | `npm ci && npm run build` |
| Publish directory | `dist` |
| Redirects/Rewrites | Rewrite `/*` to `/index.html` (SPA deep links and refresh) |
| Headers | those in `render.yaml` (Content-Security-Policy, nosniff, frame denial, referrer policy, permissions policy, HSTS, immutable cache for `/assets/*`) |

`render.yaml` in the frontend repository contains all of the above and can be used as a Blueprint (creating the service from it) or copied into the dashboard by hand.

| Build variable | Required | Value |
|---|---|---|
| `VITE_API_BASE_URL` | yes | `https://<backend-service>.onrender.com/api`. The build **fails with a clear message** if it is missing or not an http(s) URL. Baked into the bundle: rebuild after changing it |
| `VITE_APP_TIMEZONE` | recommended | `Asia/Kolkata` (equal to the backend's `APP_TIMEZONE`) |
| `NODE_VERSION` | recommended | `22` (Vite needs Node 20.19+ or 22.12+) |

Locally, copy `.env.example` to `.env` (it sets `VITE_API_BASE_URL=http://localhost:8080/api`) before `npm run build`; the dev server (`npm run dev`) does not need it.

Content-Security-Policy: scripts only from the site itself (the theme script moved from an inline block to `public/theme-init.js` for this), styles from the site plus inline style attributes (charts, colour dots), images from the site, `data:` and any https URL (profile picture), API calls to the site itself and `https://*.onrender.com`. **With a custom API domain, replace `https://*.onrender.com` in `render.yaml` (and the dashboard headers) by that exact origin**, otherwise the browser blocks the API calls.

## MongoDB Atlas
- Use a separate database and a separate database user for staging (readWrite on that database only); keep test and production data apart.
- Network Access: Render's outbound IPs are not fixed per service. Either add the outbound ranges Render lists for your region (unverified: dashboard of the service) or, for staging only, `0.0.0.0/0` with a strong unique password, least-privilege user and the dedicated staging database; tighten before production.
- M0 free: 0.5 GB, 500 connections, 100 ops/s, 10 GB transfer per 7 days, no automatic backups (private preview only), paused after 30 days idle (verified). Plan backups before real data (Atlas tier with snapshots or scheduled `mongodump`, plus the Settings export).

## Staging verification (after the first deploy)
1. `GET https://<backend>/api/health` returns `UP` for the app and MongoDB; `GET /api/accounts` without a token returns 401; `GET /actuator/env` returns 401 or 404.
2. CORS: `curl -i -X OPTIONS https://<backend>/api/accounts -H "Origin: https://<frontend>" -H "Access-Control-Request-Method: GET" -H "Access-Control-Request-Headers: authorization"` shows `Access-Control-Allow-Origin` equal to the frontend origin; the same request with another origin is refused (403).
3. Frontend: open `/login`, and a deep link such as `/accounts` followed by a browser refresh (must not 404). Browser console: no CSP or CORS errors.
4. Register a staging account, then add an account, transaction, transfer, budget, bill, recurring rule and goal; refresh after each; check the recurring transaction appeared once.
5. Pay a bill twice quickly (two tabs): one payment, one "already paid".
6. Settings: change theme and profile, sign out, sign in: values come back from the server.
7. Export a backup, clear all data, import the backup: balances match.
8. Trigger a manual redeploy (or let a free instance sleep and wake): you are still signed in (stable `JWT_SECRET`) and no data is duplicated.
9. Response headers on the frontend include `Content-Security-Policy` and `Strict-Transport-Security`.
10. Atlas: the staging database holds the test data and nothing was written to other databases. Review the Render logs for secrets (none expected) and errors.
11. Delete the staging test data (Settings > Clear all data) before real use.

## Order of work
Rotate the exposed Atlas password and create the staging user; commit and push both repositories after approval; create the Atlas staging database; deploy the backend and note its URL; deploy the frontend with `VITE_API_BASE_URL`; set `CORS_ALLOWED_ORIGINS` to the frontend URL and redeploy the backend; run the verification above; only then consider custom domains and production items (login throttling and registration control, backups, tighter Atlas access) from the readiness report.
