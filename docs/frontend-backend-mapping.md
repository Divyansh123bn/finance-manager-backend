# Frontend <-> Backend Mapping

Source of truth: `finance_manager/finance-manager` (React/Vite, axios + localStorage mock adapter).
Backend: `Finance-manager-backend` (Spring Boot 4, MongoDB, JWT resource server).
Status date: 2026-12-09. Nothing in this document has been implemented yet; it records the inspection and the proposed plan.

## 1. How the frontend talks to data today

- All data goes through `src/services/*` -> `createResourceService(path)` -> axios `apiClient`
  (`baseURL = VITE_API_BASE_URL` = `http://localhost:8080/api`, mock adapter active while `VITE_USE_MOCK_API != 'false'`).
- Generic resource contract: `GET /x`, `GET /x/:id`, `POST /x`, `PUT /x/:id`, `DELETE /x/:id`. Success bodies are plain JSON (no envelope). Errors read `error.response.data.message`.
- Resources: `accounts, transactions, transfers, categories, budgets, recurring, bills, goals, contributions`. `settings` is separate (localStorage key `finance-manager:v1:settings`).
- Every list screen loads the **whole collection** and filters, sorts and aggregates in the browser (`src/utils/*`).
- Orchestration done client-side that has no server equivalent in the mock: recurring generation (`services/recurringProcessor.js`), bill payment (`services/billPayment.js`), goal ledger rules (`services/goalActions.js`).
- No authentication in the frontend (no login screen, no Authorization header, no token storage).

## 2. Entity mapping

Legend: OK = matches, DIFF = differs (see section 5), MISSING = no backend support.

| Frontend collection | Backend document / collection | Status |
|---|---|---|
| `accounts` | `Account` / `accounts` | OK (balance is derived client-side; see transfers) |
| `transactions` | `Transaction` / `transactions` | OK, DIFF on query features |
| `transfers` | none | MISSING |
| `categories` | none | MISSING (blocks every page: `useLookups`) |
| `budgets` | `Budget` / `budgets` | OK (backend adds CUSTOM period + computed fields) |
| `recurring` | `Recurring` / `recurring` | OK, DIFF on pause/resume + generation trigger |
| `bills` | `Bill` / `bills` | OK, DIFF on payment orchestration |
| `goals` | `Goal` / `goals` | OK, DIFF on create + status |
| `contributions` | `GoalContribution` / `goal_contributions` | DIFF (nested routes, no edit, no list-all) |
| `settings` (profile/regional/prefs) | `User` (name, email only) | MISSING |
| backup export/import/clear | none | MISSING |
| auth (none) | `User` / `users`, `/api/auth/*` | backend only |

### Field-level mapping (frontend field -> backend field)

All backend documents carry `userId` (indexed) and every service queries by `userId` taken from the JWT subject. IDs are Mongo ObjectId strings; the frontend treats ids as opaque strings.

**Account** — `id, name, type(BANK|CASH|WALLET), openingBalance, currency(INR), description, isActive, createdAt, updatedAt`
Backend `AccountResponse` uses the same names (`isActive` serialized as `isActive`). Same limits (name 50, description 200), case-insensitive unique name per user.

**Transaction** — `id, title, amount, type(INCOME|EXPENSE), categoryId, accountId, date, description, status(completed|pending|failed), sourceKey, createdAt, updatedAt`
Same names. Status is lowercase on the wire (custom `@JsonValue`). `sourceKey` is response-only; unique per user (partial index).

**Budget** — `id, name, categoryId, amount, period, month, year, startDate, endDate, alertThreshold, createdAt, updatedAt`
Same names. Backend response adds `spent, remaining, overspent, utilizationPercent, status` (frontend computes these itself; the extras are harmless). Periods are MONTHLY and YEARLY only, as in the frontend (the earlier backend-only CUSTOM period was removed in Phase 2).

**Recurring** — `id, title, description, amount, type, categoryId, accountId, frequency, startDate, endDate, nextDueDate, lastGeneratedDate, status(ACTIVE|PAUSED|COMPLETED), createdAt, updatedAt`
Same names. Server computes `nextDueDate`/`status`; frontend currently also sends them.

**Bill** — `id, name, amount, categoryId, accountId, dueDate, startDate, frequency(ONE_TIME|WEEKLY|MONTHLY|QUARTERLY|YEARLY), notes, status(PENDING|PAID), paidDate, createdAt, updatedAt`
Same names. Backend response adds `displayStatus` (UPCOMING|DUE_SOON|OVERDUE|PAID); frontend derives the same value as `displayStatus` in `utils/bills.js` (same name, same 7-day rule).

**Goal** — `id, name, description, targetAmount, targetDate, category(enum key), priority(LOW|MEDIUM|HIGH), status, accountId, completedDate, createdAt, updatedAt`
Same names. Backend adds `currentAmount, remainingAmount, progressPercent`. Frontend's "saved amount" is derived from entries (`getSavedAmount`), which the backend does too.

**Contribution** — `id, goalId, type(CONTRIBUTION|WITHDRAWAL), amount, date, accountId, notes, requestId, createdAt, updatedAt`
Same names.

**Category (to build)** — `id, name, type(INCOME|EXPENSE), color`. Frontend seed has 9 defaults (Salary, Freelance, Food, Rent, Transport, Shopping, Entertainment, Utilities, Others). Frontend Categories page is still a placeholder, so only the read side is required now.

**Transfer (to build)** — `id, fromAccountId, toAccountId, amount, date, description, createdAt, updatedAt`.

**Settings (to build)** — `profile{fullName,email,phone,avatarUrl}, appearance{theme}, regional{currency,dateFormat,weekStartsOn}, notifications{5 booleans}, preferences{dashboardRange,transactionSort,landingPage,density}`.

## 3. Business rules and calculations (frontend = reference)

| Rule | Frontend | Backend |
|---|---|---|
| Account balance | opening + income - expenses + transfersIn - transfersOut - goalOut + goalIn (client, `utils/accounts.js`) | Not exposed. Internal `GoalService.balance()` ignores transfers |
| Budget spent | EXPENSE txns, same category, within [startDate,endDate] | Same |
| Budget status | percent >= 100 EXCEEDED; >= threshold WARNING (unrounded percent) | Same, but percent rounded to 2 dp first (99.996% -> EXCEEDED) |
| Budget uniqueness | category + period + year (+ month) | Same; no DB unique index (race possible) |
| Budget/Bill category must be EXPENSE; Recurring category type must equal type | enforced in form validation | Not enforced (no category store) |
| Recurrence n-th date from start date | `occurrenceDate` | `RecurrenceCalculator` identical (incl. 366 catch-up cap, resume skips missed) |
| Recurring generation | client runs on page load and after every change | Server scheduler hourly + `POST /recurring/process`; **create/update do not generate immediately** |
| Bill status | `getBillStatus`, DUE_SOON <= 7 days | Same, but uses server clock zone |
| Bill pay | create EXPENSE txn with key `bill:<id>:<dueDate>`, then PAID or advance due date | Same in `BillService.pay` |
| Goal saved amount never < 0, account never overdrawn, only ACTIVE goals accept contributions, auto-complete at target, future-date reject, requestId idempotency | `goalActions.js` | Same in `GoalService` (except transfers in balance) |
| Goal status transitions | PAUSED<-ACTIVE; COMPLETED<-ACTIVE/PAUSED; ACTIVE<-PAUSED/COMPLETED | Same |
| Goal health, required monthly, estimated completion, insights, contribution trend | client (`utils/goals.js`) | Not provided (needs all entries) |
| Transfer validation (distinct active accounts, amount <= source balance) | `validateTransfer` | none |
| Dashboard/report aggregates | client from raw lists | none (acceptable: derive client-side) |

## 4. Required API endpoint list

Existing paths already match `/api/<resource>` and the frontend base URL.

### Already implemented (keep unchanged)
`POST /auth/register`, `POST /auth/login`, `GET /health`;
`/accounts` CRUD; `/transactions` CRUD (+ filters `type, accountId, categoryId, dateFrom, dateTo`);
`/budgets` CRUD; `/recurring` CRUD + `POST /{id}/pause|resume`, `POST /process`;
`/bills` CRUD + `GET /upcoming`, `GET /overdue`, `POST /{id}/pay`, `GET /{id}/payments`;
`/goals` CRUD + `PUT /{id}/status`, `POST|GET /{id}/contributions`, `DELETE /{id}/contributions/{entryId}`.

### To add (proposed, in priority order)
1. `GET /categories` (plus POST/PUT/DELETE for the future Categories page). Per-user, seeded with the 9 defaults on registration. Validate `categoryId` on transactions, budgets, recurring and bills (existence, ownership, EXPENSE-only for budgets/bills, type match for recurring).
2. CORS configuration for the Vite origin (`http://localhost:5173`), allowing `Authorization`. Not present today; browser calls will be blocked.
3. `GET|POST /transfers`, `GET /transfers/{id}`, `DELETE /transfers/{id}`. Rules: distinct, owned, active accounts; amount > 0; amount <= source balance. Include transfers in the balance used by goal checks and in the account delete-in-use check. Optionally `PUT`.
4. Goal contributions in the shape the frontend uses:
   - `GET /goals/contributions` (all entries of the user) for progress, health, trends and account balances;
   - `PUT /goals/{id}/contributions/{entryId}` (edit; frontend `saveEntry` supports it) with the same ledger/account checks.
5. `GET /recurring/{id}/history` (transactions whose `sourceKey` starts with `recurring:<id>:`); repository method already exists for bills.
6. Account balances: either `GET /accounts/balances` or a `balance` field on `AccountResponse`, so the server and client cannot drift once transfers exist. (Client keeps its own calculation; this is a consistency aid.)
7. Settings: `GET|PUT /settings` (or `/users/me` + `/users/me/settings`) for profile and preferences; extend `User` or add a `UserSettings` document.
8. Data management: `GET /data/export`, `POST /data/import`, `DELETE /data` (clear, keeping default categories), all scoped to the authenticated user.
9. Optional later: server-side `search`/`sort`/pagination on `/transactions`, report endpoints. Not needed for parity because the frontend filters client-side.

### Frontend changes the backend work implies (minimal, service layer only)
- Auth: login/register screens (or at minimum token storage), axios request interceptor adding `Authorization: Bearer`, 401 handling. The only UI addition required.
- Remove mock adapter use via `VITE_USE_MOCK_API=false`.
- `billPayment.js` -> call `POST /bills/{id}/pay`.
- `recurringProcessor.js` -> call `POST /recurring/process`; pause/resume -> `POST /recurring/{id}/pause|resume`; stop sending `nextDueDate/status/lastGeneratedDate`.
- `goalActions.js` -> `createGoal` sends `currentAmount` in the create body; status via `PUT /goals/{id}/status`; contributions via nested routes; keep client validation for UX.

## 5. Differences and data-model mismatches

> Phase 2 resolved items 5-10 below; see section 9 for the final behavior. Items are kept for history.

1. **Backend modules already exist.** Budgets, recurring, bills and goals (with tests, 75 tests passing in the last `target/surefire-reports`, not re-run) are implemented. The real "remaining" work is categories, transfers, contribution edit/list-all, settings, data management, CORS, and frontend integration. Existing modules should only get small additive changes.
2. **No categories anywhere in the backend.** The frontend loads categories on every page, and also relies on them for type checks. Backend never validates `categoryId`.
3. **Transfers missing**, so balances differ from the frontend as soon as a transfer exists; `GoalService.balance()` documents this gap.
4. **Contribution routes differ**: frontend `/contributions` (flat, with `goalId` in body, PUT supported) vs backend `/goals/{id}/contributions` (nested, no PUT, no list-all).
5. **Goal creation flow differs**: frontend creates the goal then a separate contribution `initial:<goalId>`; backend accepts `currentAmount` and creates that entry itself (same requestId convention). Frontend must switch to the backend flow to avoid a double starting balance.
6. **Pause/resume**: frontend uses `PUT` with status changes; backend has dedicated endpoints and recomputes the schedule, and `PUT` ignores a client-sent `status`.
7. **Recurring generation trigger**: nothing generates on create/update server-side. Frontend must call `/recurring/process` after changes (as `processAfterChange` does today), or the backend should generate on create/update when due.
8. **Budget period**: backend has `CUSTOM` (with start/end dates, overlap check); frontend has only MONTHLY/YEARLY. Harmless, but frontend normalization would drop CUSTOM budgets if they were created via API.
9. **Budget percent rounding** differs at the 100% / threshold edge (see section 3).
10. **Time zone**: frontend uses browser local "today"; backend uses `Clock.systemDefaultZone()` for bill status, bill payment date, goal date checks and recurring generation. A user in a different zone than the server can see off-by-one-day status and payment dates.
11. **Error shape**: backend errors are `{success:false,message,data,timestamp}`. `message` is compatible with `getErrorMessage`, but validation failures return `message: "Validation failed"` with field messages in `data`, which the frontend would show generically. Frontend validates first, so this is low risk; improving `getErrorMessage` to read `data` is optional.
12. **Account `isActive`** must stay serialized as `isActive` (it does, via record component). Do not rename.
13. **Transaction rules**: backend only checks account ownership; frontend form allows archived accounts only when editing an existing transaction. Backend does not block creating a transaction on an archived account (frontend UI prevents it).
14. **Settings/profile**: frontend profile has `phone` and `avatarUrl`; backend `User` has only `name`, `email`. Profile email in settings is independent of the login email today.
15. **Backup format** (`finance-manager-backup` v1, ids referenced across collections) cannot be restored as-is on the server because ids are server-generated; import needs an id-remapping step.
16. **Exactly-once guarantees** depend on unique partial indexes created at startup (`spring.data.mongodb.auto-index-creation=true`); no multi-document transactions are used, so a crash between creating a payment transaction and updating the bill is repaired only by the idempotent retry (same as the frontend design).
17. **Scalability**: both sides return full lists with no pagination. Fine for parity; revisit if data grows.

## 6. Ownership / security checklist

- All existing services take `userId` from `Principal.getName()` (JWT subject) and query with `findByIdAndUserId`. Cross-user access returns 404.
- New modules must follow the same pattern: `userId` on every document, indexed, never accepted from the request body, and every referenced id (account, category, goal) verified as belonging to the same user.
- `/api/**` except register, login and health requires a valid JWT; JWT is HS256, 1h expiry, no refresh token (frontend must handle expiry by redirecting to login).
- `application.properties` references `MONGODB_URI` and `JWT_SECRET` from the environment; no secrets are committed in the properties file.

## 7. Open decisions for approval

1. Contribution API shape: keep nested backend routes and adapt the frontend service (recommended, no backend rewrite) vs add flat `/contributions` aliases.
2. Categories: per-user seeded copies (recommended) vs a shared global list.
3. Settings storage: extend `User` vs separate `user_settings` document (recommended).
4. Whether to add the minimal auth UI to the frontend now or after the remaining backend modules.
5. Recurring: server generates on create/update, or frontend keeps calling `/recurring/process`.

## 8. Implementation log

### Phase 1 - missing backend capabilities (done, 109 backend tests passing)

| Item | Result |
|---|---|
| Categories | `category` module. `GET/POST /categories`, `GET/PUT/DELETE /categories/{id}`. 9 defaults seeded per user at registration (same names, types, colors, order as the frontend seed); users with none get them on first `GET /categories`. Name unique per user and type (case-insensitive); delete or type change is blocked (409) while a transaction, budget, recurring rule or bill uses the category. |
| Category validation | Transactions and recurring rules: category must exist for the user (404 otherwise) and match the item's type (400 "Category must match the transaction type"). Budgets and bills: expense categories only (400 "Select an expense category"). |
| Transfers | `transfer` module. `GET/POST /transfers`, `GET/PUT/DELETE /transfers/{id}`. Both accounts must belong to the user and be active, accounts must differ, amount > 0 with at most 2 decimals, amount <= source balance ("Insufficient balance. Available: x"); editing leaves the transfer's own effect out of the check; deleting is always allowed (frontend parity). |
| Balances | New `AccountBalanceService` is the single formula: opening + income - expenses + transfers in - transfers out - goal contributions + goal withdrawals. `AccountResponse` gained a derived `balance`. Goal account checks now use it, so transfers are counted. |
| Account delete | Also blocked (409) when the account has transfers. |
| Goal entries | `GET /goals/contributions` (all entries of the user, newest first) and `PUT /goals/{id}/contributions/{entryId}` (edit type, amount, date, account, notes; `requestId` and goal never change). Same rules as adding: no future date, running saved amount never below zero, no linked account pushed below zero, goal auto-completes at target. Edit does not require the goal to be ACTIVE (frontend parity). |
| Recurring history | `GET /recurring/{id}/history`. |
| Settings | `settings` module, separate `user_settings` document (one per user, unique `userId`). `GET /settings` returns defaults with profile prefilled from the account until the first save; `PUT /settings` replaces all five sections (strict validation of the same option values and profile rules as the frontend). |
| Profile fields | `phone` and `avatarUrl` live in `settings.profile`, exactly where the frontend keeps them. The `User` document is unchanged (its `email` is the login identity; the profile email is independent, as in the frontend). |
| Data APIs | `data` module. `GET /data/export` (frontend backup envelope: `format: "finance-manager-backup"`, `version: 1`, `settings`, `data.{categories,accounts,transactions,transfers,budgets,recurring,bills,goals,contributions}`); `POST /data/import` (validates the whole file first, regenerates ids, remaps references and the `recurring:`/`bill:`/`initial:` keys, replaces the user's data, restores the previous data if writing fails, applies the backup settings); `DELETE /data` (removes all financial data, restores default categories, keeps settings). Limits: 50,000 records per import. |
| CORS | `app.cors.allowed-origins` (env `CORS_ALLOWED_ORIGINS`), default `http://localhost:5173,http://127.0.0.1:5173`, for `/api/**`; methods GET/POST/PUT/DELETE/OPTIONS; headers Authorization, Content-Type, Accept. Preflight needs no token; other origins get 403. |

Decisions taken during Phase 1:
- A missing or foreign `categoryId` returns 404 (same as accounts); a wrong-type category returns 400.
- Recurring generation stays server-side (hourly scheduler plus `POST /recurring/process`), as approved. Nothing was added to generate on create/update; the frontend must not generate and will call `/recurring/process` after changes (Phase 3).
- Import does not re-check budget slot uniqueness, goal ledgers or account balances (the frontend backup check does not either); it checks references, required fields, types and limits.

Test notes:
- New tests: `CategoryApiTest`, `TransferApiTest`, `GoalEntriesApiTest`, `RecurringHistoryApiTest`, `SettingsApiTest`, `DataApiTest`, `CorsApiTest` (34 tests). Two existing tests were adjusted because they used an expense category for an income item (`BudgetApiTest`, `RecurringApiTest`).
- Like the existing suite, tests use in-memory stand-ins for the Mongo repositories. Derived queries (`deleteByUserId`, `existsBy...`) and the unique `user_settings.userId` index are therefore not exercised against a real MongoDB yet.

### Still open (Phase 2 and later)
Goal creation / starting-balance duplication on the frontend side, pause/resume and bill payment frontend rework, budget percent rounding at the 100% / threshold boundary, time-zone handling, and all frontend integration (Phase 3).

## 9. Phase 2 - business-rule alignment (done)

### Final behavior

| Area | Behavior now |
|---|---|
| Budget status | Computed from the exact amounts: EXCEEDED when `spent >= amount`; WARNING when `spent * 100 >= amount * alertThreshold`; otherwise NORMAL. The rounded `utilizationPercent` is display only, so 99.9996% shows 100.00 but is WARNING, and 74.9999% shows 75.00 but is NORMAL at a 75% threshold. Known, intended divergence from the frontend: its floating-point `spent / amount * 100 >= threshold` can say NORMAL exactly at the threshold (for example 29 of 100 at 29%, because 0.29 * 100 = 28.999999999999996); the backend says WARNING, which is what the rule means. The frontend comparison should be changed to `spent * 100 >= amount * threshold` when it is integrated. |
| Budget periods | MONTHLY and YEARLY only. `CUSTOM` and the request fields `startDate`/`endDate` were removed; `period: "CUSTOM"` is a 400. `year` is required, `month` is required for MONTHLY and ignored for YEARLY. The date range is derived. Duplicate slot (same category, period, year and month) is a 409. |
| Time zone | One explicit application zone: `app.timezone` (env `APP_TIMEZONE`, default `Asia/Kolkata`). The `Clock` bean uses it, so bill status (UPCOMING/DUE_SOON/OVERDUE), bill payment dates, goal date checks and recurring generation all use "today" in that zone and never the JVM default. An invalid id fails startup. `LocalDate` values are stored in MongoDB as the start of that day in the same zone (custom converters in `MongoDateConfig`), so stored dates do not depend on the server's zone. Data written earlier with a server zone other than the application zone would be read one day off; the default matches a server running in IST. The frontend uses the browser's zone; for a user in another zone, "today" is the application's date. |
| Category rules | One method, `CategoryService.require`, for transactions, budgets, recurring rules and bills, on create and update: own category (404 otherwise), then type. Transactions/recurring need the item's own type (income item with an expense category: 400 "Category must match the transaction type"); expense items given an income category and every budget/bill with an income category: 400 "Select an expense category". Retyping or deleting a category in use is blocked. |
| Goal creation | `POST /goals` with `currentAmount` is the only way to create a starting balance: one entry, key `initial:<goalId>`, dated today (application date), no account, note "Starting balance". `PUT /goals/{id}` ignores `currentAmount`. A client posting its own `initial:<goalId>` entry gets 409. If the entry cannot be stored, the new goal is removed again. A starting balance equal to the target completes the goal at once. The frontend must therefore send `currentAmount` in the create request and must not create its own entry. |
| Recurring | Generation is backend-owned (hourly scheduler + `POST /recurring/process`) through one idempotent path (key `recurring:<id>:<date>`, unique per user). Occurrences that are already due are also generated immediately when a rule is created, edited or resumed (what the frontend did after every change); a failure there never fails the request, the scheduler retries. `POST /{id}/pause` (ACTIVE only, 409 otherwise) keeps the schedule; `POST /{id}/resume` (PAUSED only) skips what was missed and continues from the first occurrence on or after today, generating today's occurrence immediately. Editing a paused rule keeps it paused. The frontend must not generate recurring transactions and should use these endpoints instead of `PUT` with `status`. |
| Bill payment | `POST /bills/{id}/pay` is the only payment workflow. Optional `?dueDate=yyyy-MM-dd` names the cycle the user meant to pay: if the bill is no longer on that due date the call is a 409 and nothing is paid, so a double submit cannot pay the next cycle (the frontend should always send it). The expense transaction (key `bill:<id>:<dueDate>`, unique per user) is created first and idempotently; then the bill is advanced with one atomic compare-and-set (`applyPayment`: bill still PENDING and still on that due date), so of concurrent requests exactly one succeeds and the others get 409. A retry after a crash between the two steps completes without a second payment. The payment date is today in the application zone. |

### Tests
New regression tests: `BudgetStatusBoundaryTest`, `TimezoneApiTest`, `RecurringWorkflowApiTest`, `BillPaymentWorkflowApiTest`, `GoalCreationApiTest`, `CategoryConsistencyApiTest`. Existing tests changed only where the rules changed on purpose: `BudgetApiTest` (CUSTOM removed), `RecurringApiTest` and `RecurringHistoryApiTest` (creating a rule now generates what is due, so past-dated rules are created while "today" is earlier), `DataApiTest` (no separate processing step).

### Verifying persistence against a real MongoDB
The normal suite replaces the Mongo repositories with in-memory stand-ins, so derived queries, indexes, converters and the atomic bill update are not exercised by it. `src/test/java/com/financemanager/mongo/PersistenceMongoIT.java` covers them against a real server:
- unique/partial indexes exist (`users.email`, `transactions.user_source_key`, `goal_contributions.user_request_id`, `user_settings.userId`) and reject duplicates while ignoring missing keys;
- stored format: dates at application-zone midnight, money as Decimal128, `userId` on documents;
- derived queries (`existsBy...`, `findBy...StartingWith`, `deleteByUserId...`, date-range `search`) and per-user scoping;
- 8 concurrent payments of one bill cycle: exactly one 200, seven 409, one transaction, due date advanced once; `applyPayment` compare-and-set;
- 8 concurrent recurring runs: each occurrence created once;
- export, double import and clear on the real database.

Run (skipped unless the variable is set; uses a throwaway `fm_it_<random>` database that is dropped afterwards, so point it at a local or disposable server):
`MONGODB_TEST_URI=mongodb://localhost:27017 ./mvnw test -Dtest='*MongoIT'`
Ways to get a server: a local MongoDB Community install, `docker run -p 27017:27017 mongo:7`, or a free Atlas test cluster. Testcontainers would automate the Docker option but needs Docker on every machine that runs the build, so it was not added.

Status: these tests compile and are skipped cleanly without the variable. They have NOT been executed against a real MongoDB: no MongoDB or Docker is installed in the development environment and downloading one was not permitted. Treat the real-database behavior as unverified until they have been run once.

## 10. Phase 3 - frontend integration (done)

The frontend (`finance_manager/finance-manager`) now talks only to the Spring Boot API. The localStorage mock layer (`src/mock/`), the client-side recurring generator and the client-side bill payment were removed.

### Setup
- `VITE_API_BASE_URL` (in `.env`, see `.env.example`): backend base URL including `/api`; default `http://localhost:8080/api`. No other variables.
- Backend: `MONGODB_URI`, `JWT_SECRET`, `APP_TIMEZONE` (default `Asia/Kolkata`), `CORS_ALLOWED_ORIGINS` (default the Vite dev origins `localhost:5173` and `127.0.0.1:5173`). Run the frontend on 5173 or add its origin.
- Existing data kept in the old browser localStorage keys is not migrated. Use the old app's JSON export and the new Settings > Import (backup format v1 is accepted; budgets with the removed CUSTOM period are not).

### Authentication flow
1. `/login` and `/register` (public-only routes; signed-in users are redirected away). Forms validate with the backend's limits (name <= 100, email, password 8-72, confirm password) and show field errors from a 400 or a 409.
2. `POST /auth/login` or `/auth/register` returns `{ accessToken, expiresIn, user }`. The session `{ accessToken, expiresAt, user }` is kept in localStorage (`finance-manager:v1:auth`, `src/auth/`) so refresh and new tabs stay signed in; it is dropped when it expires or is unreadable, and other tabs follow sign-in/out through the `storage` event. localStorage is readable by page scripts (XSS); the token is short-lived (1 h, no refresh token). An httpOnly cookie would need backend changes and was not done.
3. `ProtectedRoute` guards every app page and remembers the target location; `PublicOnlyRoute` guards login/register. After sign-in the user returns to the page they wanted.
4. `apiClient` (`src/services/apiClient.js`) adds `Authorization: Bearer <token>` to every API request; `authClient` is used for login/register and never carries a token. A 401 on an authenticated request ends the session once (only if the failing request used the current token), the guard redirects to `/login` and the page shows "Your session has expired". Requests after sign-out carry no token, so there is no loop.
5. Sign-out (button in the header) clears the session and the cached settings.

### Module integration (frontend service -> backend)
| Module | Calls |
|---|---|
| Accounts, transactions, transfers, budgets, categories | plain resource routes `/accounts`, `/transactions`, `/transfers`, `/budgets`, `/categories`. Account balances are still derived in the browser from accounts + transactions + transfers + goal entries (same formula as the backend); the response's `balance` is ignored. |
| Recurring | `/recurring` CRUD, `POST /{id}/pause`, `POST /{id}/resume`. The frontend no longer generates anything; on app start it calls `POST /recurring/process` (the backend also generates on create/edit/resume and hourly). History is the transactions with a `recurring:<id>:` source key. |
| Bills | `/bills` CRUD; paying calls `POST /bills/{id}/pay?dueDate=<cycle>`; payments list = transactions with a `bill:` source key. |
| Goals | `/goals` CRUD; create sends `currentAmount` (the backend creates the single starting-balance entry); status via `PUT /goals/{id}/status`. |
| Contributions | list `GET /goals/contributions`; add/edit/delete via `/goals/{id}/contributions[/{entryId}]`; `requestId` kept for double-submit safety ("already recorded" 409 is treated as done). Client-side ledger/overdraw validation was removed; the backend's 400/409 message is shown. |
| Dashboard, reports | same list endpoints; calculations stay in the browser. Budget status now uses the backend's exact rule (`getBudgetStatusForAmounts`). |
| Settings, profile | local copy is a fast cache (theme/formats are needed before the first render); loaded from `GET /settings` when the app opens and saved with `PUT /settings` on every change (the server's stored value replaces the local copy; a failed save shows "Saved on this device only"). |
| Backup | export `GET /data/export`; import `POST /data/import` after a local format check and confirmation; clear `DELETE /data`; the page reloads afterwards. CSV export is built from the transaction/category/account lists. |

### Verification (what was and was not run)
- Frontend: `npm run build` passes; `npm test` 74 tests pass (budget exactness, auth storage/store, 401 handling, request routes/payloads for every service against a recording HTTP adapter); `npm run lint` shows only a warning that was already present in `useAsync.js`.
- Browser smoke test (headless Edge + Vite dev server + a small stand-in backend that follows the real contract): 12/12 steps pass - protected-route redirect, register validation, register/sign-in, JWT on API calls, refresh keeps session, redirect away from login/register, all ten module pages render without console errors, sign-out, wrong password, return-to-target after sign-in, duplicate email, 401 expiry (one sign-out, no request storm). The stand-in is not the Spring backend, so this does not prove the real request/response pairs against it; the real backend needs MongoDB, which is not available here. The backend's own 142 tests cover its side of each contract (backend code was not changed in this phase, so they were not re-run).
- Not verified: real MongoDB (`PersistenceMongoIT` still not executed) and a manual end-to-end session of the UI against the real Spring backend.

### Remaining / known issues
- Time zone: the frontend computes "today" in the browser zone (bill due-soon/overdue labels, default dates), the backend in `app.timezone`. Same for IST users; users in other zones can see a one-day difference.
- Settings: the profile `email` stays separate from the sign-in email; resetting settings sets the profile back to the account name/email.
- (Resolved in Phase 4) The Categories page is now implemented.
- Import of an old local backup keeps working only if every record passes the backend's rules (for example a CUSTOM budget period or a transaction whose category type does not match is rejected with a message listing the first problems).
- No refresh-token flow: after 1 hour the user is sent to the sign-in page.
- Code left unused after the move to the backend (kept because tests/other helpers reference them): `getLedgerError`, `getAccountEffectError`, `buildRecurringRecord` and similar helpers in `src/utils`.

## 11. Phase 4 - stabilization (final status)

### Changes
- **Categories page** (`features/categories/`, `models/category.js`): income and expense groups with colour, name and usage count, add / edit / delete through `/categories`, same Modal, form and confirm components as the other pages. Name rules mirror the backend (unique per type, <= 50, `#rrggbb`); the type is locked while a category is used; the backend's refusal to delete a category in use is shown in the dialog.
- **Old backup compatibility**: a backup generated by the pre-backend code (its sample data plus a transfer, an archived account, a withdrawal and a custom profile; `src/test/resources/old-frontend-backup*.json`) imports with the same counts and the same account balances the old frontend calculated. One defect found and fixed: a backup from a fresh install (blank profile name) was rejected; the import now fills a blank name/email from the account.
- **Contract tests** (backend): `FrontendContractApiTest` posts the exact bodies the frontend's own `to...Payload` functions build (`frontend-payloads.json`, regenerate when a builder changes) to every endpoint, plus update, archive, pay, pause/resume, settings and backup calls, and checks the field names the frontend models read. `CrossUserIsolationApiTest` checks that a second user gets 404 on every id route, empty lists, no trace in his export, and cannot reference the first user's accounts or categories. `SecurityApiTest` now also lists the Phase 1-3 endpoints as requiring a token.
- **Error messages**: a 400 "Validation failed" now shows the field messages (for example "... Amount must have at most 2 decimal places").
- **Stale screens after a refusal**: bill payment and goal actions reload their lists even when the backend refuses (for example "already paid"), so the screen shows the real state.
- **Date/time**: `todayISO()` and every "now" default go through `appNow()` (`utils/finance.js`). Set `VITE_APP_TIMEZONE` to the backend's `APP_TIMEZONE` and "today" (default dates, due-soon/overdue labels, month ranges) matches the server for any browser zone; unset keeps the browser's zone. Reviewed and fine: dates travel as `yyyy-MM-dd` strings and are never shifted by the browser; timestamps are ISO instants.
- Reviewed, no change needed: JWT (HS256, 1 h, expired/malformed/foreign-secret tokens rejected with a JSON 401, tested), the frontend's single sign-out on 401, CORS (preflight allowed for the configured origins only, tested), generic 500 body without internals, passwords hashed with BCrypt and never returned. No code path in the browser creates generated transactions or bill payments; the only creators are the user's own forms.

### Verification run
| Check | Result |
|---|---|
| Backend `./mvnw clean test` | 146 tests, 0 failures, 0 skipped |
| Frontend `npm run build` | passes |
| Frontend `npm test` | 81 tests pass |
| Frontend `npm run lint` | one warning that was already there (`useAsync.js`) |
| Browser smoke test (headless Edge, Vite dev server, stand-in backend following the contract) | 13/13 steps pass on two consecutive runs: auth flow, every page renders without console errors, categories add/duplicate/edit/delete, 401 expiry. One earlier run failed a single step on first-load timing and passed on the two re-runs. |
| `PersistenceMongoIT` against a real MongoDB | **not run**: no MongoDB, Docker or `MONGODB_TEST_URI` in this environment; nothing was downloaded |

### Real database: steps still to do (about 10 minutes)
1. Start any disposable MongoDB 6+ (local install, `docker run --rm -p 27017:27017 mongo:7`, or a free Atlas test cluster).
2. In `Finance-manager-backend`: `MONGODB_TEST_URI=mongodb://localhost:27017 ./mvnw test -Dtest='*MongoIT'` (creates and drops its own `fm_it_<random>` database). Expect 9 tests, 0 skipped. Failures to look at first: unique index creation, `BillRepositoryCustomImpl.applyPayment` (query on `id`, enum and `LocalDate` criteria), the `MongoDateConfig` converters, concurrent payment/generation counts.
3. Start the real stack once and click through it: backend with `MONGODB_URI`, `JWT_SECRET` (32+ chars) and optionally `APP_TIMEZONE`; frontend with `VITE_API_BASE_URL` (and `VITE_APP_TIMEZONE` equal to `APP_TIMEZONE`). Register, add an account, a transaction, a transfer, a bill and pay it twice quickly, a recurring rule, a goal with a starting balance, export, clear, import.
4. If an existing database already holds data written before the Phase 2 date converters, check that dates still read correctly (server zone must have been the application zone).

### Remaining production blockers
- Real MongoDB verification (above) has never been run.
- `JWT_SECRET` must be set in every environment (without it a random secret is used and every restart signs everyone out); use HTTPS and set `CORS_ALLOWED_ORIGINS` to the real frontend origin.
- No login rate limiting or lockout, no email verification and no password reset.
- Tokens live in localStorage with no refresh flow (users sign in again hourly); an httpOnly-cookie design would need backend changes.
- No multi-document transactions: multi-step operations rely on unique keys, an atomic compare-and-set (bill payment) and compensation (goal creation, import rollback). A crash mid-import can still leave partial data only if the restore itself also fails.
- No pagination; every list is loaded whole and totals are computed in the browser. Fine for personal use, a limit for heavy accounts.
- The frontend only checks decimals through the server (a third decimal place is refused by the backend with a clear message rather than blocked in the form).
- `APP_TIMEZONE` and `VITE_APP_TIMEZONE` must be kept equal by hand; one application time zone for all users.
- Operational basics are not set up: structured logging/monitoring, MongoDB backups, CI running both test suites, container/deploy configuration.

## 12. Real-stack end-to-end verification (Vite + Spring Boot + MongoDB Atlas)

Run against the real frontend (`VITE_API_BASE_URL=http://localhost:8080/api`, `VITE_APP_TIMEZONE=Asia/Kolkata`) and the real backend (`APP_TIMEZONE=Asia/Kolkata`) connected to the dedicated Atlas database `finance_manager_integration_test` (the personal `finance_manager` database was not used), driven in headless Edge through the UI with fresh test users. No mock or stand-in backend.

| Result | Detail |
|---|---|
| Scenario | 23 steps, 23 pass on two consecutive final runs: protected routes, register, sign-in/out, JWT use, accounts, categories, transactions (add/edit/delete/filters), transfers (incl. refused overdraw), budgets (status follows spending, duplicate refused), recurring (generated once on creation, catch-up of 3 missed occurrences, no duplicates after reloads or `/process`, pause/resume), bills (pay once, next cycle, repeat payment refused with 409, overdue), goals (starting balance stored once, contribution, withdrawal, edit, refused over-withdrawal), dashboard and reports figures against stored data, profile/settings (saved on the server, survive refresh and a new sign-in), backup export, import into a second user (balances equal), clear, invalid and expired tokens. |
| Persistence | Read back from Atlas: Decimal128 amounts, `Date` dates, generated recurring and bill transactions carry their `sourceKey`; the test users exist only in the test database (0 in `finance_manager`); no leftover `fm_it_*` databases from the integration tests. |
| Isolation | Second user: all lists empty (UI and API), no trace of the first user in pages, dashboard, reports or export; GET/PUT/DELETE on the first user's accounts, transactions, budgets, bills and goals, paying a bill, listing entries and posting to an account all return 404. |
| Auth | No token, garbage token and tampered token get 401 on every protected route; an invalid stored token signs the browser out once with the "session expired" notice and no request storm; a session past its expiry time is dropped on load without API calls. |
| Browser | 0 JavaScript or console errors; every failed request (14) was a deliberate refusal; the only requests without a token were CORS preflights and sign-in/register. |

Defects found and fixed (each reproduced first):
1. **`PUT /api/settings` returned 409** when two first-time saves overlapped (unique `userId` index): the service now retries once as an update (`SettingsService`, regression test in `SettingsApiTest`), and the frontend saves settings one after another in the order changed (`SettingsProvider`).
2. **A slow settings load overwrote a newer local edit**, which the next save then wrote back to the server (a profile change was lost): the server copy is now applied only if nothing was saved locally meanwhile (`settingsStore.applyServerSettings`, test in `stabilization.test.mjs`).
3. **The "Backup imported" message disappeared** when imported settings changed the display format and remounted the page: the flash message is now kept for the page load (`DataSection`).

Observations, not changed: after an explicit sign-out the next sign-in returns to the page that was open (the route guard's "return to where you were"); a session ended by a 401 in one tab signs the other tabs out without the notice (it is kept per tab); development builds issue duplicate GETs on page load because of React StrictMode.

Still open: `.env.example` in the backend contains a real connection string and must be replaced by a placeholder (and the Atlas password rotated) before the first commit; the production items in section 11.
