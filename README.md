# ◆ Job Application Tracker

![CI](https://github.com/re15/job-application-tracker/actions/workflows/ci.yml/badge.svg)
![Java](https://img.shields.io/badge/Java-17-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F)
![React](https://img.shields.io/badge/React-19-61DAFB)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-336791)

A job search tracker built around a **drag-and-drop board**. Every status change is recorded in an audit trail and drives a small **workflow engine**: applying schedules a follow-up reminder, a reply closes it, and an offer adds "reply to the offer". Interviews go to your calendar through a **subscribable iCalendar feed** (no setup) or **Google Calendar sync over OAuth 2.0 with PKCE**. Due reminders can be **emailed**, and the statistics page shows your funnel and which job sources actually lead to interviews.

**🔗 Live demo:** _add your deployed URL here_ · log in with **`demo@jobtracker.dev` / `demo1234`** or click *Try the demo account* (a fictional 10-week job search)

![Board](docs/screenshots/03-board.png)

| Today: interviews, reminders and stale applications | Application with history, interviews and reminders |
|---|---|
| ![Today](docs/screenshots/02-today.png) | ![Application](docs/screenshots/05-application.png) |
| **Funnel, weekly activity and conversion by source** | **Calendar feed and Google Calendar connection** |
| ![Statistics](docs/screenshots/06-stats.png) | ![Settings](docs/screenshots/07-settings.png) |

---

## Features

- **Applications:** company, role, location, work mode, salary range, job URL, source, priority, contact and notes. Search everything, filter by status, source, work mode or "no reply for 3+ weeks", and sort the table by any column.
- **Board:** five columns (Saved → Applied → Interview → Offer / Rejected). Drag a card to change its status or its order; the move is saved instantly and recorded.
- **Status history:** an append-only timeline of every change, with an optional note ("Rejection email", "Verbal offer").
- **Automatic follow-ups** (configurable, default 7 days after applying), closed automatically when the company answers.
- **Interviews:** type, time, duration, place, interviewer, preparation notes and outcome. Scheduling one moves the application to *Interview* and adds a "send a thank-you note" reminder.
- **Calendars**
  - A private **ICS subscription URL** for Google Calendar, Outlook or Apple Calendar, with a rotatable secret
  - One-click **`.ics` download** per interview
  - Optional **Google Calendar sync**: events are created, updated and deleted as interviews change
- **Reminders:** manual and automatic, overdue highlighting, and optional **email** (one digest per user when reminders come due)
- **Today page:** upcoming interviews as an agenda, reminders due in the next two days, and applications with no reply for 3+ weeks
- **Statistics:** response, interview and offer rates, median days to a reply, the funnel, weekly activity, and interview rate **per source**
- **Roles:** users listed in `ADMIN_EMAILS` get an `ADMIN` role and can read instance-wide numbers (`/api/admin/overview`)
- Swagger UI for the whole API

## Engineering highlights

| Concern | How it's handled |
|---|---|
| **Workflow rules as a pure function** | `Workflow.onStatusChange(from, to, …)` returns a list of actions (set applied date, create reminder, close automatic reminders) as a sealed interface. The service just applies them. Every rule is unit-tested without Spring or a database, and user-created reminders are never touched. |
| **Audit trail** | `status_changes` is append-only; the entity has no setters and `updatable = false` columns. Statistics read the history, so an application that went *Applied → Interview → Rejected* still counts as *interviewed*. |
| **OAuth 2.0 done properly** | Authorization-code flow with **PKCE (S256)** and `access_type=offline`. The one-time `state` and code verifier are stored server-side for 10 minutes and **deleted as they're read** (`DELETE … RETURNING`), so a callback can't be replayed or forged. Only the `calendar.events` scope is requested. Expired access tokens are refreshed on demand; a revoked grant (`invalid_grant` / 401) removes the connection cleanly. |
| **Tokens encrypted at rest** | Refresh and access tokens are stored with **AES-256-GCM** (random 96-bit IV per value, authenticated, so tampering is detected). A database dump alone doesn't expose anyone's Google account. |
| **Sync never blocks or breaks the user** | Calendar sync runs **after commit** (`@TransactionalEventListener` + `@Async`). Google being slow or down never delays or rolls back an edit; errors are stored on the interview and shown in the UI. An event deleted in Google is recreated on the next change. |
| **Exactly-once reminder emails** | The email job claims due rows with `UPDATE … WHERE id IN (SELECT … FOR UPDATE SKIP LOCKED) RETURNING …`, so several app instances never email the same reminder twice. If SMTP fails, the claim is released and the reminder is retried. Reminders are grouped into one email per user. |
| **Standards-compliant iCalendar** | A small RFC 5545 writer: CRLF line endings, TEXT escaping, and **75-octet line folding that never splits a UTF-8 character**, which is what Outlook and Google need to parse reliably. |
| **Cheap drag-and-drop ordering** | Cards use fractional positions, so moving one updates **one row** (the midpoint between its new neighbours) instead of renumbering the column. |
| **Funnel statistics in SQL** | One CTE builds each application's journey with `bool_or`, `FILTER` and `min(...) FILTER`; `percentile_cont` gives the median reply time and `generate_series` fills empty weeks. |
| **Security** | Stateless JWT with a `scope` claim mapped to authorities, `@PreAuthorize` for the admin endpoint, BCrypt, per-user ownership on every query (404 for others' data), validated URLs (`http(s)` only, no `javascript:`), and the public feed reachable only through an unguessable, rotatable token. |
| **Testing** | 27 tests: workflow rules, ICS escaping and folding, AES-GCM (round trip, tampering, wrong key), PKCE, and **Testcontainers PostgreSQL** integration tests for the whole API: history, reminders, board order, search, validation, ownership, statistics, admin role and the feed. The **full Google OAuth + sync flow** runs against a local fake Google server (consent URL, callback, replay protection, encrypted storage, create/update/delete event, revoke). |

## Architecture

```mermaid
flowchart LR
    UI[React SPA] -->|JWT| API[REST controllers]
    API --> AS[ApplicationService]
    AS --> WF[Workflow<br/>pure rules]
    AS --> DB[(PostgreSQL)]
    API --> IS[InterviewService]
    IS --> AS
    IS -. InterviewChangedEvent .-> SL[CalendarSyncListener<br/>after commit, async]
    SL --> GS[GoogleCalendarService<br/>OAuth 2.0 + PKCE]
    GS -->|AES-GCM tokens| DB
    GS --> G[(Google Calendar API)]
    API --> ST[StatsService<br/>SQL]
    ST --> DB
    J[ReminderEmailJob<br/>SKIP LOCKED] --> DB
    J --> M[SMTP]
    CAL[Calendar apps] -->|secret URL| F[ICS feed] --> DB
```

See [docs/architecture.md](docs/architecture.md) for the data model, the OAuth sequence and the workflow rules.

## Tech stack

**Backend:** Java 17 · Spring Boot 3.5 (Web, Data JPA with Specifications, JDBC, Security / OAuth2 Resource Server, method security, Validation, Mail, Scheduling, Async) · `RestClient` · PostgreSQL · Flyway · springdoc-openapi
**Frontend:** React 19 · Vite · React Router · Recharts · native HTML5 drag-and-drop
**Testing:** JUnit 5 · Mockito · AssertJ · Testcontainers · JDK `HttpServer` as a fake Google
**DevOps:** Docker · docker-compose · GitHub Actions · Render + Neon (free tiers)

## Run it locally

**Docker:** `docker compose up --build`, then open http://localhost:8093

**Without Docker** (Java 17, Node 20+, PostgreSQL 14+):

```bash
psql -d postgres -c "CREATE ROLE travel LOGIN PASSWORD 'travel';"   # skip if it exists
psql -d postgres -c "CREATE DATABASE job_tracker OWNER travel;"

cd backend && ./gradlew bootRun           # API on http://localhost:8093
cd frontend && npm install && npm run dev   # UI on http://localhost:5176
```

### Configuration

| Variable | Purpose | Default |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL | local `job_tracker` |
| `JWT_SECRET` | JWT signing key (≥ 32 chars) | dev-only value |
| `TOKEN_ENCRYPTION_KEY` | 32-byte base64 key for stored OAuth tokens (`openssl rand -base64 32`) | derived from `JWT_SECRET` |
| `PUBLIC_URL` / `API_URL` | Where the UI / API are reachable (the same URL in the Docker image) | `localhost:5176` / `localhost:8093` |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` | Google Calendar sync; off when empty | — |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD` | SMTP for reminder emails; off when `MAIL_HOST` is empty | — |
| `ADMIN_EMAILS` | Comma-separated emails that get the `ADMIN` role | — |
| `DEMO_DATA_ENABLED` | Rebuild the demo account on start-up | `true` |

### Optional: Google Calendar sync (free)

1. In [Google Cloud Console](https://console.cloud.google.com/), create a project and enable the **Google Calendar API**.
2. Configure the **OAuth consent screen** (External, testing mode is fine) and add yourself as a test user.
3. Create **Credentials → OAuth client ID → Web application** with the redirect URI `http://localhost:8093/api/integrations/google/callback` (or `<API_URL>/api/integrations/google/callback` when deployed).
4. Set `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET`, restart, and click **Connect Google Calendar** in Settings.

Without this, the **calendar subscription URL** in Settings already shows interviews in Google Calendar, Outlook or Apple Calendar.

### Optional: reminder emails (free)

With a Gmail account, create an [app password](https://myaccount.google.com/apppasswords) and set `MAIL_HOST=smtp.gmail.com`, `MAIL_USERNAME=you@gmail.com`, `MAIL_PASSWORD=<app password>`.

## Tests

```bash
cd backend
./gradlew test    # integration tests use Testcontainers when Docker is available
TEST_DB_URL=jdbc:postgresql://localhost:5432/job_tracker_test ./gradlew test   # or a local DB
```

## API overview (full docs at `/swagger-ui.html`)

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/auth/register`, `/api/auth/login` | Get a JWT |
| GET/PATCH | `/api/auth/me` | Profile, follow-up interval, email reminders |
| GET/POST | `/api/applications` | Search, filter and sort / create |
| GET | `/api/applications/board` | Applications grouped into columns, in board order |
| GET/PUT/DELETE | `/api/applications/{id}` | Detail with history, interviews and reminders / update / delete |
| POST | `/api/applications/{id}/status` | Move (status and/or position); records history, runs the workflow |
| POST | `/api/applications/{id}/interviews` | Schedule an interview |
| GET | `/api/interviews/upcoming` | Interviews in the next N days |
| PUT/DELETE | `/api/interviews/{id}` | Update / delete (synced to Google) |
| GET | `/api/interviews/{id}/ics` | Download as `.ics` |
| GET/POST | `/api/reminders`, `/api/applications/{id}/reminders` | Open reminders / add one |
| POST/PUT/DELETE | `/api/reminders/{id}`, `/api/reminders/{id}/done` | Update, complete, delete |
| GET | `/api/stats` | Funnel, rates, weekly activity, per-source conversion |
| GET/POST | `/api/calendar/feed`, `/api/calendar/feed/rotate` | Private feed URL / new secret |
| GET | `/api/public/calendar/{token}.ics` | The subscribable feed (no login) |
| GET/POST/DELETE | `/api/integrations/google`, `/connect`, `/sync` | Google Calendar connection |
| GET | `/api/admin/overview` | Instance numbers (`ADMIN` only) |

## Deploying for free

Same steps as [Smart Travel Planner](https://github.com/re15/smart-travel-planner#deploy-for-free): a Neon PostgreSQL database plus Render using [`render.yaml`](render.yaml). After the first deploy, set `PUBLIC_URL` and `API_URL` to the Render URL. Free instances sleep when idle; due reminder emails go out when the app next wakes.

## Possible next steps

- Import a job posting from its URL (parse title and company from the page's structured data)
- Gmail integration that suggests status changes from recruiter emails
- Weekly summary email

All demo data is fictional: the companies, people and links are made up.
