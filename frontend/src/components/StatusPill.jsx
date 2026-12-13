import { STATUS_LABEL } from '../format.js';

const ICON = { SAVED: '☆', APPLIED: '➤', INTERVIEW: '◎', OFFER: '✓', REJECTED: '✕' };

/** Status is always shown as icon + text, never colour alone. */
export default function StatusPill({ status }) {
  return <span className={`pill pill-${status.toLowerCase()}`}><span aria-hidden="true">{ICON[status]}</span> {STATUS_LABEL[status]}</span>;
}
