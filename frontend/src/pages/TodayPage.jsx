import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api.js';
import { useAuth } from '../auth.jsx';
import Alert from '../components/Alert.jsx';
import { formatDateTime, formatTime, KIND_LABEL, percent, relative } from '../format.js';

function Tile({ label, value, sub }) {
  return (
    <div className="tile">
      <span className="tile-label">{label}</span>
      <span className="tile-value">{value}</span>
      {sub && <span className="tile-sub">{sub}</span>}
    </div>
  );
}

function dayLabel(iso) {
  const d = new Date(iso);
  const today = new Date();
  const tomorrow = new Date(Date.now() + 86400_000);
  if (d.toDateString() === today.toDateString()) return 'Today';
  if (d.toDateString() === tomorrow.toDateString()) return 'Tomorrow';
  return new Intl.DateTimeFormat(undefined, { weekday: 'long', day: 'numeric', month: 'short' }).format(d);
}

export default function TodayPage() {
  const { user } = useAuth();
  const [interviews, setInterviews] = useState(null);
  const [reminders, setReminders] = useState(null);
  const [stats, setStats] = useState(null);
  const [stale, setStale] = useState([]);
  const [error, setError] = useState(null);

  const load = useCallback(() => {
    Promise.all([
      api('/api/interviews/upcoming?days=14'),
      api('/api/reminders'),
      api('/api/stats'),
      api('/api/applications?staleOnly=true&sort=statusChangedAt&direction=asc'),
    ]).then(([i, r, s, st]) => { setInterviews(i); setReminders(r); setStats(s.overview); setStale(st); }).catch(setError);
  }, []);
  useEffect(() => { load(); }, [load]);

  const done = async (r) => {
    setReminders((list) => list.filter((x) => x.id !== r.id));
    await api(`/api/reminders/${r.id}/done`, { method: 'POST' }).catch(setError);
  };

  if (error) return <Alert error={error} />;
  if (!stats) return <div className="page-loading">Loading…</div>;

  const due = reminders.filter((r) => new Date(r.dueAt) < new Date(Date.now() + 2 * 86400_000));
  const later = reminders.filter((r) => !due.includes(r));
  const weekDelta = stats.appliedThisWeek - stats.appliedLastWeek;

  if (stats.total === 0) {
    return (
      <div className="card empty stack">
        <h2>Welcome, {user.displayName}!</h2>
        <p className="muted">Add the first job you're interested in. Once you apply, follow-up reminders are scheduled
          automatically.</p>
        <div><Link to="/applications/new" className="btn btn-primary">+ Add your first job</Link></div>
      </div>
    );
  }

  return (
    <div className="stack-lg">
      <div>
        <h1>Hi {user.displayName.split(' ')[0]}</h1>
        <p className="muted">{due.length > 0 ? `${due.length} thing${due.length > 1 ? 's' : ''} to do in the next two days.` : 'Nothing urgent. Nice work.'}</p>
      </div>

      <div className="tiles">
        <Tile label="Applied this week" value={stats.appliedThisWeek}
              sub={weekDelta === 0 ? 'Same as last week' : `${weekDelta > 0 ? '+' : ''}${weekDelta} vs last week`} />
        <Tile label="Waiting for a reply" value={stats.awaitingReply}
              sub={stats.staleApplications > 0 ? `${stats.staleApplications} for over 3 weeks` : 'All recent'} />
        <Tile label="Upcoming interviews" value={stats.upcomingInterviews} sub="Next one below" />
        <Tile label="Interview rate" value={percent(stats.interviewRate)} sub={`${stats.interviewed} of ${stats.applied} applications`} />
      </div>

      <div className="grid-dashboard">
        <section className="card stack">
          <div className="row-between">
            <h3>Upcoming interviews</h3>
            <Link to="/board" className="small">Board →</Link>
          </div>
          {interviews.length === 0 ? <p className="muted small">No interviews in the next two weeks.</p> : (
            <ul className="list agenda">
              {interviews.map((i, idx) => (
                <li key={i.id}>
                  {(idx === 0 || dayLabel(interviews[idx - 1].startsAt) !== dayLabel(i.startsAt)) && (
                    <div className="agenda-day">{dayLabel(i.startsAt)}</div>
                  )}
                  <Link to={`/applications/${i.applicationId}`} className="agenda-item">
                    <span className="agenda-time">{formatTime(i.startsAt)}</span>
                    <span>
                      <strong>{i.company}</strong> · {KIND_LABEL[i.kind]}
                      <span className="muted small block">{i.roleTitle}{i.location && ` · ${i.location}`}</span>
                    </span>
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </section>

        <section className="card stack">
          <h3>To do</h3>
          {due.length === 0 && <p className="muted small">No reminders due in the next two days.</p>}
          <ul className="list">
            {due.map((r) => (
              <li key={r.id} className="list-row reminder">
                <label className="checkbox">
                  <input type="checkbox" onChange={() => done(r)} aria-label={`Mark done: ${r.message}`} />
                  <span>
                    {r.message}
                    <span className="block small"><Link to={`/applications/${r.applicationId}`}>{r.company}</Link>
                      <span className={r.overdue ? 'text-over' : 'muted'}> · {r.overdue ? '⚠ overdue, ' : ''}{relative(r.dueAt)}</span></span>
                  </span>
                </label>
              </li>
            ))}
          </ul>
          {later.length > 0 && (
            <details>
              <summary className="small muted">{later.length} later</summary>
              <ul className="list">
                {later.map((r) => (
                  <li key={r.id} className="list-row small">
                    <span>{r.message} · <Link to={`/applications/${r.applicationId}`}>{r.company}</Link></span>
                    <span className="muted nowrap">{formatDateTime(r.dueAt)}</span>
                  </li>
                ))}
              </ul>
            </details>
          )}
        </section>
      </div>

      {stale.length > 0 && (
        <section className="card stack">
          <h3>No reply for 3+ weeks</h3>
          <p className="muted small">A short, polite follow-up often gets an answer. Otherwise move them to Rejected to keep the board honest.</p>
          <ul className="list">
            {stale.map((a) => (
              <li key={a.id} className="list-row">
                <span><Link to={`/applications/${a.id}`} className="strong">{a.company}</Link> · {a.roleTitle}</span>
                <span className="muted small nowrap">applied {a.daysInStatus} days ago</span>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}
