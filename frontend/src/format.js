export const STATUSES = ['SAVED', 'APPLIED', 'INTERVIEW', 'OFFER', 'REJECTED'];
export const STATUS_LABEL = { SAVED: 'Saved', APPLIED: 'Applied', INTERVIEW: 'Interview', OFFER: 'Offer', REJECTED: 'Rejected' };
export const SOURCE_LABEL = {
  LINKEDIN: 'LinkedIn', COMPANY_SITE: 'Company site', JOB_BOARD: 'Job board', REFERRAL: 'Referral',
  RECRUITER: 'Recruiter', OTHER: 'Other',
};
export const MODE_LABEL = { ONSITE: 'On-site', HYBRID: 'Hybrid', REMOTE: 'Remote' };
export const KIND_LABEL = {
  PHONE_SCREEN: 'Phone screen', TECHNICAL: 'Technical', BEHAVIOURAL: 'Behavioural', SYSTEM_DESIGN: 'System design',
  ONSITE: 'On-site', FINAL: 'Final', OTHER: 'Other',
};
export const OUTCOME_LABEL = { PENDING: 'Pending', PASSED: 'Passed', FAILED: 'Not passed', CANCELLED: 'Cancelled' };
export const PRIORITY_LABEL = { 1: 'Low', 2: 'Medium', 3: 'High' };

const dateFmt = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short', year: 'numeric' });
const shortDateFmt = new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short' });
const dateTimeFmt = new Intl.DateTimeFormat(undefined, { weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
const timeFmt = new Intl.DateTimeFormat(undefined, { hour: '2-digit', minute: '2-digit' });
const rtf = new Intl.RelativeTimeFormat(undefined, { numeric: 'auto' });

export const formatDate = (iso) => (iso ? dateFmt.format(new Date(iso.length === 10 ? `${iso}T00:00:00` : iso)) : '—');
export const formatShortDate = (iso) => shortDateFmt.format(new Date(iso.length === 10 ? `${iso}T00:00:00` : iso));
export const formatDateTime = (iso) => (iso ? dateTimeFmt.format(new Date(iso)) : '—');
export const formatTime = (iso) => timeFmt.format(new Date(iso));

/** "in 3 days", "yesterday", "in 2 hours". */
export function relative(iso) {
  if (!iso) return '';
  const diffMs = new Date(iso).getTime() - Date.now();
  const abs = Math.abs(diffMs);
  if (abs < 3600_000) return rtf.format(Math.round(diffMs / 60_000), 'minute');
  if (abs < 86400_000) return rtf.format(Math.round(diffMs / 3600_000), 'hour');
  return rtf.format(Math.round(diffMs / 86400_000), 'day');
}

export const percent = (v) => (v === null || v === undefined ? '—' : `${Math.round(v * 100)}%`);

export function salary(a) {
  if (!a.salaryMin && !a.salaryMax) return null;
  const fmt = new Intl.NumberFormat(undefined, {
    style: 'currency', currency: a.salaryCurrency || 'EUR', notation: 'compact', maximumFractionDigits: 0,
  });
  if (a.salaryMin && a.salaryMax) return `${fmt.format(a.salaryMin)}–${fmt.format(a.salaryMax)}`;
  return fmt.format(a.salaryMin || a.salaryMax);
}

/** <input type="datetime-local"> value (local time) <-> ISO instant. */
export function toLocalInput(iso) {
  const d = iso ? new Date(iso) : new Date();
  const pad = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}
export const fromLocalInput = (value) => new Date(value).toISOString();
