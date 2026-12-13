import { useCallback, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { api, qs } from '../api.js';
import Alert from '../components/Alert.jsx';
import { formatDateTime, relative, salary, SOURCE_LABEL, STATUSES, STATUS_LABEL } from '../format.js';

function Card({ app, onDragStart, dragging }) {
  return (
    <Link to={`/applications/${app.id}`} className={`job-card${dragging ? ' dragging' : ''}`} draggable
          onDragStart={(e) => onDragStart(e, app)} data-id={app.id}>
      <div className="row-between">
        <strong className="job-company">{app.company}</strong>
        {app.priority === 3 && <span className="prio" title="High priority">★ High</span>}
      </div>
      <div className="job-role">{app.roleTitle}</div>
      <div className="job-meta">
        {[app.location, salary(app)].filter(Boolean).join(' · ')}
      </div>
      <div className="job-flags">
        {app.nextInterviewAt && <span className="flag flag-interview">◎ {formatDateTime(app.nextInterviewAt)}</span>}
        {app.reminderOverdue && <span className="flag flag-overdue">⚠ Follow-up overdue</span>}
        {app.stale && <span className="flag flag-stale">⏳ No reply for {app.daysInStatus} days</span>}
        {!app.nextInterviewAt && !app.reminderOverdue && !app.stale && (
          <span className="muted small">{app.status === 'SAVED' ? 'Saved' : STATUS_LABEL[app.status]} {relative(app.statusChangedAt)}</span>
        )}
      </div>
    </Link>
  );
}

export default function BoardPage() {
  const [board, setBoard] = useState(null);
  const [filters, setFilters] = useState({ q: '', source: '', minPriority: '' });
  const [error, setError] = useState(null);
  const [drag, setDrag] = useState(null);
  const [over, setOver] = useState(null);

  const load = useCallback(() => {
    api(`/api/applications/board?${qs(filters)}`).then((b) => setBoard(b.columns)).catch(setError);
  }, [filters]);
  useEffect(() => {
    const t = setTimeout(load, filters.q ? 250 : 0);
    return () => clearTimeout(t);
  }, [load, filters.q]);

  const total = useMemo(() => (board ? Object.values(board).reduce((n, c) => n + c.length, 0) : 0), [board]);

  const onDragStart = (e, app) => {
    e.dataTransfer.effectAllowed = 'move';
    e.dataTransfer.setData('text/plain', String(app.id));
    setDrag(app);
  };

  /** Where in the column the card would land: before the first card whose middle is below the pointer. */
  const beforeIdAt = (columnEl, y) => {
    const cards = [...columnEl.querySelectorAll('.job-card:not(.dragging)')];
    const next = cards.find((c) => {
      const r = c.getBoundingClientRect();
      return y < r.top + r.height / 2;
    });
    return next ? Number(next.dataset.id) : null;
  };

  const onDrop = async (e, status) => {
    e.preventDefault();
    setOver(null);
    if (!drag) return;
    const beforeId = beforeIdAt(e.currentTarget, e.clientY);
    const moved = { ...drag, status };
    // Optimistic update so the card stays where it was dropped.
    setBoard((prev) => {
      const next = Object.fromEntries(Object.entries(prev).map(([k, list]) => [k, list.filter((a) => a.id !== drag.id)]));
      const list = [...next[status]];
      const idx = beforeId ? list.findIndex((a) => a.id === beforeId) : -1;
      list.splice(idx === -1 ? list.length : idx, 0, moved);
      next[status] = list;
      return next;
    });
    setDrag(null);
    try {
      await api(`/api/applications/${drag.id}/status`, { method: 'POST', body: { status, beforeId } });
      if (status !== drag.status) load(); // reminders and flags may have changed
    } catch (err) {
      setError(err);
      load();
    }
  };

  return (
    <div className="stack-lg">
      <div className="page-head">
        <div>
          <h1>Board</h1>
          <p className="muted">{total} applications. Drag a card to change its status; every move is recorded.</p>
        </div>
      </div>
      <div className="card filters">
        <input type="search" placeholder="Search company, role, location or notes" value={filters.q}
               onChange={(e) => setFilters({ ...filters, q: e.target.value })} aria-label="Search" />
        <select value={filters.source} onChange={(e) => setFilters({ ...filters, source: e.target.value })} aria-label="Source">
          <option value="">All sources</option>
          {Object.entries(SOURCE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
        </select>
        <select value={filters.minPriority} onChange={(e) => setFilters({ ...filters, minPriority: e.target.value })} aria-label="Priority">
          <option value="">Any priority</option>
          <option value="3">High only</option>
          <option value="2">Medium and up</option>
        </select>
      </div>
      <Alert error={error} />
      {!board ? <div className="page-loading">Loading…</div> : (
        <div className="board">
          {STATUSES.map((status) => (
            <section key={status} className={`column column-${status.toLowerCase()}${over === status ? ' drop-target' : ''}`}
                     onDragOver={(e) => { e.preventDefault(); setOver(status); }}
                     onDragLeave={(e) => { if (!e.currentTarget.contains(e.relatedTarget)) setOver(null); }}
                     onDrop={(e) => onDrop(e, status)} aria-label={`${STATUS_LABEL[status]} column`}>
              <header className="column-head">
                <span>{STATUS_LABEL[status]}</span>
                <span className="count">{board[status].length}</span>
              </header>
              <div className="column-body">
                {board[status].map((app) => (
                  <Card key={app.id} app={app} onDragStart={onDragStart} dragging={drag?.id === app.id} />
                ))}
                {board[status].length === 0 && <p className="column-empty">Drop cards here</p>}
              </div>
            </section>
          ))}
        </div>
      )}
    </div>
  );
}
