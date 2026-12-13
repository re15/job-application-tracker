import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { api } from '../api.js';
import { useAuth } from '../auth.jsx';
import Alert from '../components/Alert.jsx';
import FieldError from '../components/FieldError.jsx';

const GOOGLE_RESULT = {
  connected: ['success', 'Google Calendar connected. Your upcoming interviews are being added.'],
  denied: ['warning', 'Google Calendar was not connected: access was not granted.'],
  failed: ['error', 'Connecting Google Calendar failed. Please try again.'],
};

function Profile() {
  const { user, setUser } = useAuth();
  const [form, setForm] = useState({ displayName: user.displayName, followUpDays: user.followUpDays, emailReminders: user.emailReminders });
  const [saved, setSaved] = useState(false);
  const [error, setError] = useState(null);
  const save = async (e) => {
    e.preventDefault();
    setError(null);
    try {
      setUser(await api('/api/auth/me', { method: 'PATCH', body: { ...form, followUpDays: Number(form.followUpDays) } }));
      setSaved(true);
      setTimeout(() => setSaved(false), 2500);
    } catch (err) {
      setError(err);
    }
  };
  return (
    <form className="card stack" onSubmit={save}>
      <h3>Profile and reminders</h3>
      <label>Name
        <input value={form.displayName} onChange={(e) => setForm({ ...form, displayName: e.target.value })} required maxLength={100} />
      </label>
      <label>Suggest a follow-up this many days after applying
        <input type="number" min="0" max="60" value={form.followUpDays}
               onChange={(e) => setForm({ ...form, followUpDays: e.target.value })} />
        <span className="muted small">0 turns automatic follow-ups off.</span>
        <FieldError error={error} field="followUpDays" />
      </label>
      <label className="checkbox">
        <input type="checkbox" checked={form.emailReminders} onChange={(e) => setForm({ ...form, emailReminders: e.target.checked })} />
        Email me when a reminder is due (if the server has email set up)
      </label>
      <Alert error={error} />
      <div className="row-end">
        {saved && <span className="text-good small">✓ Saved</span>}
        <button className="btn btn-primary">Save</button>
      </div>
    </form>
  );
}

function CalendarFeed() {
  const [url, setUrl] = useState('');
  const [copied, setCopied] = useState(false);
  useEffect(() => { api('/api/calendar/feed').then((r) => setUrl(r.url)).catch(() => {}); }, []);
  const copy = async () => {
    await navigator.clipboard.writeText(url);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };
  const rotate = async () => {
    if (!window.confirm('Create a new link? Calendars subscribed to the old link stop updating.')) return;
    setUrl((await api('/api/calendar/feed/rotate', { method: 'POST' })).url);
  };
  return (
    <section className="card stack">
      <h3>Calendar subscription</h3>
      <p className="muted small">Works with any calendar, no account connection needed. In Google Calendar choose
        <em> Other calendars → From URL</em>; in Outlook <em>Add calendar → Subscribe from web</em>; on a Mac
        <em> File → New Calendar Subscription</em>. Keep this link private.</p>
      <div className="row">
        <input readOnly value={url} className="grow mono" aria-label="Calendar feed URL" onFocus={(e) => e.target.select()} />
        <button className="btn" onClick={copy}>{copied ? '✓ Copied' : 'Copy'}</button>
      </div>
      <button className="btn btn-ghost btn-small align-start" onClick={rotate}>Create a new link</button>
    </section>
  );
}

function GoogleCalendar() {
  const [params, setParams] = useSearchParams();
  const [status, setStatus] = useState(null);
  const [error, setError] = useState(null);
  const [message, setMessage] = useState(null);
  const result = GOOGLE_RESULT[params.get('google')];

  const load = () => api('/api/integrations/google').then(setStatus).catch(setError);
  useEffect(() => { load(); }, []);

  const connect = async () => {
    setError(null);
    try {
      window.location.href = (await api('/api/integrations/google/connect', { method: 'POST' })).url;
    } catch (err) {
      setError(err);
    }
  };
  const sync = async () => {
    const r = await api('/api/integrations/google/sync', { method: 'POST' }).catch(setError);
    if (r) setMessage(`${r.synced} upcoming interview${r.synced === 1 ? '' : 's'} synced.`);
  };
  const disconnect = async () => {
    await api('/api/integrations/google', { method: 'DELETE' });
    setParams({}, { replace: true });
    load();
  };

  if (!status) return null;
  return (
    <section className="card stack">
      <h3>Google Calendar sync</h3>
      {result && <Alert kind={result[0]}>{result[1]}</Alert>}
      {!status.available ? (
        <p className="muted small">Not configured on this server. To enable it, create a free OAuth client in Google
          Cloud Console and set <code>GOOGLE_CLIENT_ID</code> and <code>GOOGLE_CLIENT_SECRET</code> (see the README).
          The calendar subscription above works without it.</p>
      ) : status.connected ? (
        <>
          <p>✓ Connected as <strong>{status.googleEmail || 'your Google account'}</strong>. New and changed interviews
            are added to your primary calendar automatically.</p>
          <div className="row">
            <button className="btn" onClick={sync}>Sync upcoming interviews now</button>
            <button className="btn btn-danger-ghost" onClick={disconnect}>Disconnect</button>
          </div>
        </>
      ) : (
        <>
          <p className="muted small">Adds interviews to your Google Calendar as they're scheduled and keeps them up to date.
            Only permission to manage events is requested.</p>
          <div><button className="btn btn-primary" onClick={connect}>Connect Google Calendar</button></div>
        </>
      )}
      {message && <Alert kind="success">{message}</Alert>}
      <Alert error={error} />
    </section>
  );
}

export default function SettingsPage() {
  return (
    <div className="stack-lg narrow">
      <h1>Settings</h1>
      <Profile />
      <CalendarFeed />
      <GoogleCalendar />
    </div>
  );
}
