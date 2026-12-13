import { useEffect, useState } from 'react';
import { Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import { api } from '../api.js';
import Alert from '../components/Alert.jsx';
import StatusPill from '../components/StatusPill.jsx';
import { formatShortDate, percent, SOURCE_LABEL, STATUSES } from '../format.js';

const SERIES = ['#257de0', '#f47230'];

function Tile({ label, value, sub }) {
  return (
    <div className="tile">
      <span className="tile-label">{label}</span>
      <span className="tile-value">{value}</span>
      {sub && <span className="tile-sub">{sub}</span>}
    </div>
  );
}

/** Funnel as horizontal bars: one hue, each bar labelled with count and share of applications sent. */
function Funnel({ o }) {
  const steps = [
    ['Applied', o.applied], ['Got a reply', o.responded], ['Interviewed', o.interviewed], ['Offer', o.offers],
  ];
  return (
    <div className="funnel" role="table" aria-label="Application funnel">
      {steps.map(([label, n]) => {
        const share = o.applied ? n / o.applied : 0;
        return (
          <div className="funnel-row" role="row" key={label}>
            <span className="funnel-label" role="rowheader">{label}</span>
            <div className="funnel-track" role="cell">
              <div className="funnel-bar" style={{ width: `${Math.max(share * 100, n ? 1.5 : 0)}%` }} title={`${n} (${percent(share)})`} />
            </div>
            <span className="funnel-value" role="cell"><strong>{n}</strong> <span className="muted">{percent(share)}</span></span>
          </div>
        );
      })}
    </div>
  );
}

function WeekTooltip({ active, payload, label }) {
  if (!active || !payload?.length) return null;
  return (
    <div className="chart-tooltip">
      <strong>Week of {formatShortDate(label)}</strong>
      {payload.map((p) => (
        <span key={p.dataKey}><span className="swatch" style={{ background: p.color }} />{p.name}: {p.value}</span>
      ))}
    </div>
  );
}

export default function StatsPage() {
  const [stats, setStats] = useState(null);
  const [error, setError] = useState(null);
  useEffect(() => { api('/api/stats').then(setStats).catch(setError); }, []);
  if (error) return <Alert error={error} />;
  if (!stats) return <div className="page-loading">Loading…</div>;
  const o = stats.overview;

  return (
    <div className="stack-lg">
      <div>
        <h1>Statistics</h1>
        <p className="muted">Computed from each application's full history, so one that reached an interview and was
          later rejected still counts as interviewed.</p>
      </div>

      <div className="tiles tiles-5">
        <Tile label="Applications sent" value={o.applied} sub={`${o.total} tracked in total`} />
        <Tile label="Response rate" value={percent(o.responseRate)} sub={`${o.responded} got a reply`} />
        <Tile label="Interview rate" value={percent(o.interviewRate)} sub={`${o.interviewed} reached an interview`} />
        <Tile label="Offer rate" value={percent(o.offerRate)} sub={`${o.offers} offer${o.offers === 1 ? '' : 's'}`} />
        <Tile label="Typical reply time" value={o.medianDaysToResponse === null ? '—' : `${Math.round(o.medianDaysToResponse)} days`}
              sub="Median, applying to first answer" />
      </div>

      <div className="grid-dashboard">
        <section className="card stack">
          <h3>Funnel</h3>
          <Funnel o={o} />
        </section>
        <section className="card stack">
          <h3>Where applications are now</h3>
          <ul className="list">
            {STATUSES.map((s) => (
              <li key={s} className="list-row"><StatusPill status={s} /><strong className="num">{o.byStatus[s]}</strong></li>
            ))}
          </ul>
        </section>
      </div>

      <section className="card stack">
        <h3>Weekly activity</h3>
        <p className="muted small">Applications sent and interviews held, last 12 weeks.</p>
        <div style={{ width: '100%', height: 260 }}>
          <ResponsiveContainer>
            <BarChart data={stats.weekly} barGap={2} margin={{ top: 8, right: 8, left: -18, bottom: 0 }}>
              <CartesianGrid vertical={false} stroke="#e7e7e7" />
              <XAxis dataKey="weekStart" tickFormatter={formatShortDate} tick={{ fontSize: 12, fill: '#64707d' }}
                     axisLine={{ stroke: '#c2c2c2' }} tickLine={false} />
              <YAxis allowDecimals={false} tick={{ fontSize: 12, fill: '#64707d' }} axisLine={false} tickLine={false} />
              <Tooltip content={<WeekTooltip />} cursor={{ fill: 'rgba(0,0,0,0.04)' }} />
              <Legend iconType="circle" wrapperStyle={{ fontSize: 13 }} />
              <Bar dataKey="applied" name="Applications" fill={SERIES[0]} radius={[4, 4, 0, 0]} maxBarSize={18} isAnimationActive={false} />
              <Bar dataKey="interviews" name="Interviews" fill={SERIES[1]} radius={[4, 4, 0, 0]} maxBarSize={18} isAnimationActive={false} />
            </BarChart>
          </ResponsiveContainer>
        </div>
      </section>

      <section className="card stack">
        <h3>Which sources work?</h3>
        <p className="muted small">Share of applications from each source that reached an interview.</p>
        <table className="table">
          <thead>
            <tr><th>Source</th><th className="num">Sent</th><th className="num">Interviews</th><th className="num">Offers</th><th>Interview rate</th></tr>
          </thead>
          <tbody>
            {stats.bySource.map((s) => (
              <tr key={s.source}>
                <td>{SOURCE_LABEL[s.source]}</td>
                <td className="num">{s.applied}</td>
                <td className="num">{s.interviewed}</td>
                <td className="num">{s.offers}</td>
                <td>
                  <div className="rate">
                    <div className="rate-track"><div className="rate-bar" style={{ width: `${(s.interviewRate || 0) * 100}%` }} /></div>
                    <span className="num rate-value">{percent(s.interviewRate)}</span>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>
    </div>
  );
}
