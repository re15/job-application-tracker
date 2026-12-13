import { useState } from 'react';
import { fromLocalInput, KIND_LABEL, OUTCOME_LABEL, toLocalInput } from '../format.js';
import Alert from './Alert.jsx';

function defaultStart() {
  const d = new Date(Date.now() + 2 * 86400_000);
  d.setHours(10, 0, 0, 0);
  return d.toISOString();
}

export default function InterviewForm({ initial, onSubmit, onCancel }) {
  const [form, setForm] = useState({
    startsAt: toLocalInput(initial?.startsAt || defaultStart()),
    durationMinutes: initial?.durationMinutes || 60,
    kind: initial?.kind || 'PHONE_SCREEN',
    location: initial?.location || '',
    interviewer: initial?.interviewer || '',
    notes: initial?.notes || '',
    outcome: initial?.outcome || 'PENDING',
  });
  const [error, setError] = useState(null);
  const set = (key) => (e) => setForm({ ...form, [key]: e.target.value });

  const submit = async (e) => {
    e.preventDefault();
    setError(null);
    try {
      await onSubmit({ ...form, startsAt: fromLocalInput(form.startsAt), durationMinutes: Number(form.durationMinutes) });
    } catch (err) {
      setError(err);
    }
  };

  return (
    <form onSubmit={submit} className="grid-form inset">
      <label>When
        <input type="datetime-local" value={form.startsAt} onChange={set('startsAt')} required />
      </label>
      <label>Duration (minutes)
        <input type="number" min="5" max="600" step="5" value={form.durationMinutes} onChange={set('durationMinutes')} />
      </label>
      <label>Type
        <select value={form.kind} onChange={set('kind')}>
          {Object.entries(KIND_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
        </select>
      </label>
      <label>Where
        <input value={form.location} onChange={set('location')} placeholder="Video link, address or phone" />
      </label>
      <label>With
        <input value={form.interviewer} onChange={set('interviewer')} placeholder="Interviewer name" />
      </label>
      {initial ? (
        <label>Outcome
          <select value={form.outcome} onChange={set('outcome')}>
            {Object.entries(OUTCOME_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
          </select>
        </label>
      ) : <div />}
      <label className="span-3">Preparation notes
        <textarea rows={3} value={form.notes} onChange={set('notes')} />
      </label>
      <div className="span-3 stack">
        <Alert error={error} />
        <div className="row-end">
          <button type="button" className="btn" onClick={onCancel}>Cancel</button>
          <button className="btn btn-primary">{initial ? 'Save interview' : 'Schedule interview'}</button>
        </div>
      </div>
    </form>
  );
}
