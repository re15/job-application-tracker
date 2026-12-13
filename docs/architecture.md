# Architecture

## Data model

```mermaid
erDiagram
    users ||--o{ applications : owns
    users ||--o| google_connections : "may connect"
    users ||--o{ oauth_states : "pending sign-in"
    applications ||--o{ status_changes : "history (append-only)"
    applications ||--o{ interviews : has
    applications ||--o{ reminders : has

    users { bigint id PK
            text email UK
            text role "USER | ADMIN"
            int follow_up_days
            bool email_reminders
            text calendar_token UK "secret for the ICS feed" }
    applications { bigint id PK
            text company
            text role_title
            text status "SAVED..REJECTED"
            text source
            int priority
            date applied_on
            float board_position "fractional ordering"
            timestamptz status_changed_at }
    status_changes { bigint id PK
            text from_status
            text to_status
            timestamptz changed_at
            text note }
    interviews { bigint id PK
            timestamptz starts_at
            int duration_minutes
            text kind
            text outcome
            text google_event_id
            text calendar_sync_error }
    reminders { bigint id PK
            timestamptz due_at
            text message
            bool done
            bool automatic
            timestamptz emailed_at }
    google_connections { bigint user_id PK
            text refresh_token_enc "AES-256-GCM"
            text access_token_enc "AES-256-GCM"
            timestamptz access_expires_at }
    oauth_states { text state PK
            text code_verifier
            timestamptz expires_at "10 minutes" }
```

Everything a user owns is deleted with `ON DELETE CASCADE`. Every repository query includes the owner's id, and a missing or foreign id returns 404, so the API never reveals whether another user's record exists.

## Status workflow

| Move | Automatic actions |
|---|---|
| → Applied (from Saved or on creation) | set *applied on* to today if empty; reminder "Follow up with X if you haven't heard back" after the user's follow-up interval (0 = off) |
| → Interview / Rejected | set *applied on* if empty; close open **automatic** reminders (they replied) |
| → Offer | close automatic reminders; reminder "Reply to the offer from X" in 2 days |
| Interview scheduled | move Saved/Applied → Interview (recorded with the note "Interview scheduled"); reminder "Send a thank-you note…" 3 hours after it ends |

The rules live in `Workflow.onStatusChange`, a pure function returning actions; `ApplicationService` applies them inside the same transaction as the status change and the history row.

## Google Calendar connection

```mermaid
sequenceDiagram
    participant B as Browser
    participant A as API
    participant G as Google
    B->>A: POST /api/integrations/google/connect (JWT)
    A->>A: store state + PKCE verifier (10 min)
    A-->>B: consent URL (code_challenge, S256, calendar.events)
    B->>G: consent
    G-->>B: redirect to /callback?code&state
    B->>A: GET /callback (no JWT)
    A->>A: DELETE state RETURNING user, verifier (single use)
    A->>G: exchange code + verifier
    G-->>A: access + refresh token
    A->>A: encrypt (AES-GCM) and store; sync upcoming interviews
    A-->>B: 302 to /settings?google=connected
```

After that, every interview change publishes an `InterviewChangedEvent`. A listener runs **after the transaction commits**, on a background thread, and creates, updates or deletes the Google event. Failures are stored on the interview (`calendar_sync_error`) and shown next to it; they never affect the user's edit.

## Reminder emails

A scheduled job (every minute) runs one statement that claims due reminders and marks them as emailed:

```sql
UPDATE reminders r SET emailed_at = now()
FROM users u, applications a
WHERE r.id IN (SELECT id FROM reminders
               WHERE NOT done AND emailed_at IS NULL AND due_at <= :now
               ORDER BY due_at LIMIT 200
               FOR UPDATE SKIP LOCKED)
  AND u.id = r.owner_id AND a.id = r.application_id AND u.email_reminders
RETURNING ...
```

`SKIP LOCKED` lets several instances run the job at once without sending duplicates. Reminders are grouped into one email per user; if sending fails, `emailed_at` is reset so the next run retries. Moving a reminder to a new time clears `emailed_at`, so it's emailed again when the new time comes.

## Statistics

A single CTE (`journey`) reduces each application's history to flags with `bool_or(...)` and timestamps with `min(...) FILTER (WHERE ...)`:

- **applied**: anything not still sitting in Saved without an applied date
- **responded**: reached Interview, Offer or Rejected
- **interviewed**: reached Interview or Offer at any point
- **median days to reply**: `percentile_cont(0.5)` over first answer minus applied time

Weekly activity uses `generate_series` over the last 12 ISO weeks so weeks with no activity still appear.
