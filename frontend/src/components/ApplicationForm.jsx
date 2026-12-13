import { useState } from 'react';
import { MODE_LABEL, PRIORITY_LABEL, SOURCE_LABEL, STATUSES, STATUS_LABEL } from '../format.js';
import Alert from './Alert.jsx';
import FieldError from './FieldError.jsx';

const EMPTY = {
  company: '', roleTitle: '', location: '', workMode: '', salaryMin: '', salaryMax: '', salaryCurrency: 'EUR',
  jobUrl: '', source: 'LINKEDIN', status: 'SAVED', priority: 2, appliedOn: '', contactName: '', contactEmail: '', notes: '',
};

export function toForm(a) {
  if (!a) return EMPTY;
  const form = { ...EMPTY };
  Object.keys(EMPTY).forEach((k) => { form[k] = a[k] ?? EMPTY[k]; });
  return form;
}

function toRequest(form) {
  const blank = (v) => (v === '' ? null : v);
  return {
    ...form,
    workMode: blank(form.workMode),
    salaryMin: blank(form.salaryMin),
    salaryMax: blank(form.salaryMax),
    salaryCurrency: form.salaryMin || form.salaryMax ? form.salaryCurrency : null,
    appliedOn: blank(form.appliedOn),
    priority: Number(form.priority),
  };
}

export default function ApplicationForm({ initial, onSubmit, submitLabel, onCancel, showStatus = false }) {
  const [form, setForm] = useState(() => toForm(initial));
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const set = (key) => (e) => setForm({ ...form, [key]: e.target.value });

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await onSubmit(toRequest(form));
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  };

  return (
    <form onSubmit={submit} className="grid-form">
      <label className="span-2">Company
        <input value={form.company} onChange={set('company')} required maxLength={120} autoFocus />
        <FieldError error={error} field="company" />
      </label>
      <label>Priority
        <select value={form.priority} onChange={set('priority')}>
          {[3, 2, 1].map((p) => <option key={p} value={p}>{PRIORITY_LABEL[p]}</option>)}
        </select>
      </label>
      <label className="span-2">Role
        <input value={form.roleTitle} onChange={set('roleTitle')} required maxLength={160} />
        <FieldError error={error} field="roleTitle" />
      </label>
      {showStatus ? (
        <label>Status
          <select value={form.status} onChange={set('status')}>
            {STATUSES.map((s) => <option key={s} value={s}>{STATUS_LABEL[s]}</option>)}
          </select>
        </label>
      ) : (
        <label>Applied on
          <input type="date" value={form.appliedOn} onChange={set('appliedOn')} />
        </label>
      )}
      <label>Location
        <input value={form.location} onChange={set('location')} maxLength={120} placeholder="City or Remote" />
      </label>
      <label>Work mode
        <select value={form.workMode} onChange={set('workMode')}>
          <option value="">Not specified</option>
          {Object.entries(MODE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
        </select>
      </label>
      <label>Found via
        <select value={form.source} onChange={set('source')}>
          {Object.entries(SOURCE_LABEL).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
        </select>
      </label>
      <label>Salary from
        <input type="number" min="0" step="1000" value={form.salaryMin} onChange={set('salaryMin')} />
        <FieldError error={error} field="salaryRangeValid" />
      </label>
      <label>Salary to
        <input type="number" min="0" step="1000" value={form.salaryMax} onChange={set('salaryMax')} />
      </label>
      <label>Currency
        <input value={form.salaryCurrency} onChange={set('salaryCurrency')} maxLength={3} placeholder="EUR" />
        <FieldError error={error} field="salaryCurrency" />
      </label>
      <label className="span-3">Job posting URL
        <input type="url" value={form.jobUrl} onChange={set('jobUrl')} placeholder="https://…" />
        <FieldError error={error} field="jobUrl" />
      </label>
      <label>Contact name
        <input value={form.contactName} onChange={set('contactName')} maxLength={120} />
      </label>
      <label className="span-2">Contact email
        <input type="email" value={form.contactEmail} onChange={set('contactEmail')} />
        <FieldError error={error} field="contactEmail" />
      </label>
      <label className="span-3">Notes
        <textarea rows={4} value={form.notes} onChange={set('notes')} placeholder="Stack, team, questions to ask…" />
      </label>
      <div className="span-3 stack">
        <Alert error={error && !Object.keys(error.fieldErrors || {}).length ? error : null} />
        {error && Object.keys(error.fieldErrors || {}).length > 0 && <Alert>Please fix the highlighted fields.</Alert>}
        <div className="row-end">
          {onCancel && <button type="button" className="btn" onClick={onCancel}>Cancel</button>}
          <button className="btn btn-primary" disabled={busy}>{busy ? 'Saving…' : submitLabel}</button>
        </div>
      </div>
    </form>
  );
}
