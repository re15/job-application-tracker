import { useCallback, useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { api } from '../api.js';
import Alert from '../components/Alert.jsx';
import ApplicationForm from '../components/ApplicationForm.jsx';
import InterviewForm from '../components/InterviewForm.jsx';
import StatusPill from '../components/StatusPill.jsx';
import {
  formatDate, formatDateTime, fromLocalInput, KIND_LABEL, MODE_LABEL, OUTCOME_LABEL, PRIORITY_LABEL, relative, salary,
  SOURCE_LABEL, STATUSES, STATUS_LABEL, toLocalInput,
} from '../format.js';

function StatusChanger({ app, onChanged }) {
  const [status, setStatus] = useState(app.status);
  const [note, setNote] = useState('');
  const [error, setError] = useState(null);
  useEffect(() => setStatus(app.status), [app.status]);
  const changed = status !== app.status;

  const save = async (e) => {
    e.preventDefault();
    setError(null);
    try {
      await api(`/api/applications/${app.id}/status`, { method: 'POST', body: { status, note } });
      setNote('');
      onChanged();
    } catch (err) {
      setError(err);
    }
  };

  return (
    <form onSubmit={save} className="status-changer">
      <label className="inline">Move to
        <select value={status} onChange={(e) => setStatus(e.target.value)}>
          {STATUSES.map((s) => <option key={s} value={s}>{STATUS_LABEL[s]}</option>)}
        </select>
      </label>
      {changed && (
        <>
          <input value={note} onChange={(e) => setNote(e.target.value)} placeholder="Note (optional), e.g. Rejection email"
                 maxLength={500} className="grow" />
          <button className="btn btn-primary btn-small">Save</button>
        </>
      )}
      <Alert error={error} />
    </form>
  );
}

function downloadIcs(id) {
  api(`/api/interviews/${id}/ics`, { raw: true })
    .then((blob) => {
      const url = URL.createObjectURL(blob);
      const a = Object.assign(document.createElement('a'), { href: url, download: `interview-${id}.ics` });
      a.click();
      URL.revokeObjectURL(url);
    });
}

function Interviews({ appId, interviews, reload }) {
  const [editing, setEditing] = useState(null); // 'new' | interview
  const [error, setError] = useState(null);
  const save = async (body) => {
    if (editing === 'new') await api(`/api/applications/${appId}/interviews`, { method: 'POST', body });
    else await api(`/api/interviews/${editing.id}`, { method: 'PUT', body });
    setEditing(null);
    reload();
  };
  const remove = async (i) => {
    if (!window.confirm('Delete this interview?')) return;
    try {
      await api(`/api/interviews/${i.id}`, { method: 'DELETE' });
      reload();
    } catch (err) {
      setError(err);
    }
  };
  return (
    <section className="card stack">
      <div className="row-between">
        <h3>Interviews</h3>
        {!editing && <button className="btn btn-small" onClick={() => setEditing('new')}>+ Schedule interview</button>}
      </div>
      <Alert error={error} />
      {editing === 'new' && <InterviewForm onSubmit={save} onCancel={() => setEditing(null)} />}
      {interviews.length === 0 && editing !== 'new' && <p className="muted small">No interviews yet. Scheduling one moves the application to Interview.</p>}
      <ul className="list">
        {interviews.map((i) => (
          editing?.id === i.id ? <li key={i.id}><InterviewForm initial={i} onSubmit={save} onCancel={() => setEditing(null)} /></li> : (
            <li key={i.id} className="list-row interview-row">
              <div>
                <div className="strong">{KIND_LABEL[i.kind]} · {formatDateTime(i.startsAt)}
                  <span className="muted small"> ({i.durationMinutes} min, {relative(i.startsAt)})</span></div>
                <div className="muted small">{[i.location, i.interviewer && `with ${i.interviewer}`].filter(Boolean).join(' · ')}</div>
                {i.notes && <div className="small notes">{i.notes}</div>}
                <div className="row wrap small">
                  <span className={`outcome outcome-${i.outcome.toLowerCase()}`}>{OUTCOME_LABEL[i.outcome]}</span>
                  {i.onGoogleCalendar && <span className="badge">On Google Calendar</span>}
                  {i.calendarSyncError && <span className="text-over small">Calendar sync failed: {i.calendarSyncError}</span>}
                </div>
              </div>
              <div className="row-actions">
                <button className="btn btn-ghost btn-small" onClick={() => downloadIcs(i.id)} title="Add to any calendar app">.ics</button>
                <button className="btn btn-ghost btn-small" onClick={() => setEditing(i)}>Edit</button>
                <button className="btn btn-icon" onClick={() => remove(i)} aria-label="Delete interview">×</button>
              </div>
            </li>
          )
        ))}
      </ul>
    </section>
  );
}

function Reminders({ appId, reminders, reload }) {
  const [adding, setAdding] = useState(false);
  const [form, setForm] = useState({ message: '', dueAt: toLocalInput(new Date(Date.now() + 3 * 86400_000).toISOString()) });
  const [error, setError] = useState(null);
  const add = async (e) => {
    e.preventDefault();
    try {
      await api(`/api/applications/${appId}/reminders`, { method: 'POST', body: { ...form, dueAt: fromLocalInput(form.dueAt) } });
      setAdding(false);
      setForm({ ...form, message: '' });
      reload();
    } catch (err) {
      setError(err);
    }
  };
  const toggle = async (r) => {
    await api(`/api/reminders/${r.id}/done?done=${!r.done}`, { method: 'POST' });
    reload();
  };
  return (
    <section className="card stack">
      <div className="row-between">
        <h3>Reminders</h3>
        {!adding && <button className="btn btn-small" onClick={() => setAdding(true)}>+ Add reminder</button>}
      </div>
      {adding && (
        <form onSubmit={add} className="stack inset">
          <input value={form.message} onChange={(e) => setForm({ ...form, message: e.target.value })} required maxLength={300}
                 placeholder="e.g. Send portfolio link to the recruiter" autoFocus aria-label="Reminder" />
          <div className="row">
            <input type="datetime-local" value={form.dueAt} onChange={(e) => setForm({ ...form, dueAt: e.target.value })} required aria-label="Due" />
            <button type="button" className="btn" onClick={() => setAdding(false)}>Cancel</button>
            <button className="btn btn-primary">Add</button>
          </div>
          <Alert error={error} />
        </form>
      )}
      {reminders.length === 0 && !adding && <p className="muted small">No reminders.</p>}
      <ul className="list">
        {reminders.map((r) => (
          <li key={r.id} className={`list-row reminder${r.done ? ' done' : ''}`}>
            <label className="checkbox">
              <input type="checkbox" checked={r.done} onChange={() => toggle(r)} />
              <span>{r.message}{r.automatic && <span className="muted small"> · automatic</span>}</span>
            </label>
            <span className={`small nowrap ${r.overdue ? 'text-over' : 'muted'}`}>{r.overdue && '⚠ '}{formatDateTime(r.dueAt)}</span>
          </li>
        ))}
      </ul>
    </section>
  );
}

export default function ApplicationPage() {
  const { id } = useParams();
  const navigate = useNavigate();
  const [detail, setDetail] = useState(null);
  const [editing, setEditing] = useState(false);
  const [error, setError] = useState(null);

  const load = useCallback(() => api(`/api/applications/${id}`).then(setDetail).catch(setError), [id]);
  useEffect(() => { load(); }, [load]);

  if (error && !detail) return <div className="stack"><Alert error={error} /><Link to="/board">Back to the board</Link></div>;
  if (!detail) return <div className="page-loading">Loading…</div>;
  const app = detail.application;

  const remove = async () => {
    if (!window.confirm(`Delete ${app.company}? Its history, interviews and reminders are deleted too.`)) return;
    await api(`/api/applications/${app.id}`, { method: 'DELETE' });
    navigate('/board', { replace: true });
  };

  return (
    <div className="stack-lg">
      <Link to="/board" className="small">← Board</Link>
      <div className="page-head">
        <div>
          <h1>{app.company}</h1>
          <p className="lead">{app.roleTitle}</p>
          <div className="row wrap">
            <StatusPill status={app.status} />
            <span className="muted small">since {formatDate(app.statusChangedAt)} ({app.daysInStatus} days)</span>
            {app.stale && <span className="flag flag-stale">⏳ No reply for 3+ weeks: follow up or close it</span>}
          </div>
        </div>
        <div className="row">
          {!editing && <button className="btn" onClick={() => setEditing(true)}>Edit details</button>}
          <button className="btn btn-danger-ghost" onClick={remove}>Delete</button>
        </div>
      </div>

      {editing ? (
        <div className="card">
          <ApplicationForm initial={app} submitLabel="Save changes" onCancel={() => setEditing(false)}
            onSubmit={async (body) => { await api(`/api/applications/${app.id}`, { method: 'PUT', body }); setEditing(false); load(); }} />
        </div>
      ) : (
        <div className="grid-detail">
          <div className="stack-lg">
            <section className="card stack">
              <StatusChanger app={app} onChanged={load} />
              <dl className="facts">
                <div><dt>Applied</dt><dd>{formatDate(app.appliedOn)}</dd></div>
                <div><dt>Location</dt><dd>{[app.location, MODE_LABEL[app.workMode]].filter(Boolean).join(' · ') || '—'}</dd></div>
                <div><dt>Salary</dt><dd>{salary(app) || '—'}</dd></div>
                <div><dt>Found via</dt><dd>{SOURCE_LABEL[app.source]}</dd></div>
                <div><dt>Priority</dt><dd>{PRIORITY_LABEL[app.priority]}</dd></div>
                <div><dt>Contact</dt><dd>{app.contactName || app.contactEmail
                  ? <>{app.contactName} {app.contactEmail && <a href={`mailto:${app.contactEmail}`}>{app.contactEmail}</a>}</> : '—'}</dd></div>
              </dl>
              {app.jobUrl && <a href={app.jobUrl} target="_blank" rel="noopener noreferrer" className="small">Open job posting ↗</a>}
              {app.notes && <div className="notes">{app.notes}</div>}
            </section>
            <Interviews appId={app.id} interviews={detail.interviews} reload={load} />
            <Reminders appId={app.id} reminders={detail.reminders} reload={load} />
          </div>
          <section className="card">
            <h3>History</h3>
            <ol className="timeline">
              {[...detail.history].reverse().map((h, i) => (
                <li key={i}>
                  <div className="row wrap">
                    {h.from ? <><span className="muted small">{STATUS_LABEL[h.from]} →</span> <StatusPill status={h.to} /></>
                      : <span className="strong small">Added as {STATUS_LABEL[h.to]}</span>}
                  </div>
                  <div className="muted small">{formatDateTime(h.at)}</div>
                  {h.note && h.note !== 'Created' && <div className="small">“{h.note}”</div>}
                </li>
              ))}
            </ol>
          </section>
        </div>
      )}
    </div>
  );
}
