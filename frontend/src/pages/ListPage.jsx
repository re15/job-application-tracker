import { useEffect, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { api, qs } from '../api.js';
import Alert from '../components/Alert.jsx';
import StatusPill from '../components/StatusPill.jsx';
import { formatDate, MODE_LABEL, relative, salary, SOURCE_LABEL, STATUSES, STATUS_LABEL } from '../format.js';

const COLUMNS = [
  ['company', 'Company'], ['roleTitle', 'Role'], ['status', 'Status'], ['appliedOn', 'Applied'],
  ['statusChangedAt', 'Last change'], ['priority', 'Priority'],
];

export default function ListPage() {
  const [params, setParams] = useSearchParams();
  const filters = Object.fromEntries(params.entries());
  const [rows, setRows] = useState(null);
  const [error, setError] = useState(null);
  const sort = filters.sort || 'statusChangedAt';
  const direction = filters.direction || 'desc';

  useEffect(() => {
    const t = setTimeout(() => {
      api(`/api/applications?${qs({ ...filters, sort, direction })}`).then(setRows).catch(setError);
    }, filters.q ? 250 : 0);
    return () => clearTimeout(t);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [params.toString()]);

  const update = (key, value) => {
    const next = new URLSearchParams(params);
    if (value) next.set(key, value); else next.delete(key);
    setParams(next, { replace: true });
  };
  const sortBy = (key) => {
    const next = new URLSearchParams(params);
    next.set('sort', key);
    next.set('direction', sort === key && direction === 'desc' ? 'asc' : 'desc');
    setParams(next, { replace: true });
  };

  return (
    <div className="stack-lg">
      <div className="page-head">
        <div>
          <h1>All applications</h1>
          <p className="muted">{rows ? `${rows.length} shown` : ' '}</p>
        </div>
      </div>
      <div className="card filters">
        <input type="search" placeholder="Search company, role, location or notes" value={filters.q || ''}
               onChange={(e) => update('q', e.target.value)} aria-label="Search" />
        <select value={filters.status || ''} onChange={(e) => update('status', e.target.value)} aria-label="Status">
          <option value="">All statuses</option>
          {STATUSES.map((s) => <option key={s} value={s}>{STATUS_LABEL[s]}</option>)}
        </select>
        <select value={filters.source || ''} onChange={(e) => update('source', e.target.value)} aria-label="Source">
          <option value="">All sources</option>
          {Object.entries(SOURCE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
        </select>
        <select value={filters.workMode || ''} onChange={(e) => update('workMode', e.target.value)} aria-label="Work mode">
          <option value="">Any work mode</option>
          {Object.entries(MODE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
        </select>
        <label className="checkbox small">
          <input type="checkbox" checked={filters.staleOnly === 'true'} onChange={(e) => update('staleOnly', e.target.checked ? 'true' : '')} />
          No reply for 3+ weeks
        </label>
      </div>
      <Alert error={error} />
      <div className="card table-card">
        {!rows ? <div className="page-loading">Loading…</div> : rows.length === 0 ? (
          <div className="empty muted">No applications match these filters.</div>
        ) : (
          <div className="table-scroll-x">
            <table className="table">
              <thead>
                <tr>
                  {COLUMNS.map(([key, label]) => (
                    <th key={key} aria-sort={sort === key ? (direction === 'asc' ? 'ascending' : 'descending') : 'none'}>
                      <button className="th-sort" onClick={() => sortBy(key)}>
                        {label}{sort === key && <span aria-hidden="true">{direction === 'asc' ? ' ↑' : ' ↓'}</span>}
                      </button>
                    </th>
                  ))}
                  <th>Source</th>
                  <th>Salary</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((a) => (
                  <tr key={a.id}>
                    <td><Link to={`/applications/${a.id}`} className="strong">{a.company}</Link>
                      {a.stale && <span className="flag flag-stale inline-flag">⏳ stale</span>}
                      {a.reminderOverdue && <span className="flag flag-overdue inline-flag">⚠ follow up</span>}
                    </td>
                    <td>{a.roleTitle}<div className="muted small">{[a.location, MODE_LABEL[a.workMode]].filter(Boolean).join(' · ')}</div></td>
                    <td><StatusPill status={a.status} /></td>
                    <td className="nowrap">{formatDate(a.appliedOn)}</td>
                    <td className="nowrap muted">{relative(a.statusChangedAt)}</td>
                    <td>{['', 'Low', 'Medium', 'High'][a.priority]}</td>
                    <td>{SOURCE_LABEL[a.source]}</td>
                    <td className="nowrap">{salary(a) || <span className="muted">—</span>}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
