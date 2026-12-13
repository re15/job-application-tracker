import { useState } from 'react';
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '../auth.jsx';
import Alert from '../components/Alert.jsx';
import FieldError from '../components/FieldError.jsx';

export default function AuthPage({ mode }) {
  const isLogin = mode === 'login';
  const { user, login, register } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [form, setForm] = useState({ email: '', password: '', displayName: '' });
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);

  if (user) return <Navigate to={location.state?.from || '/'} replace />;
  const set = (key) => (e) => setForm({ ...form, [key]: e.target.value });

  const submit = async (e, demo) => {
    e?.preventDefault();
    setBusy(true);
    setError(null);
    try {
      if (demo) await login('demo@jobtracker.dev', 'demo1234');
      else if (isLogin) await login(form.email, form.password);
      else await register(form);
      navigate(location.state?.from || '/', { replace: true });
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="auth-layout">
      <section className="auth-hero">
        <h1>Keep your job search organised, and never forget to follow up.</h1>
        <p>Every application on one board, from saved to offer. Status changes are recorded, follow-ups are
          scheduled for you, and interviews land in your calendar.</p>
        <ul className="hero-list">
          <li>🗂️ Drag-and-drop board with a full history of every status change</li>
          <li>⏰ Automatic follow-up reminders, plus optional reminder emails</li>
          <li>📅 Interviews in Google Calendar, Outlook or Apple Calendar</li>
          <li>📊 Response, interview and offer rates, and which sources work best</li>
        </ul>
      </section>
      <section className="card auth-card">
        <h2>{isLogin ? 'Log in' : 'Create an account'}</h2>
        <form onSubmit={submit} className="stack">
          {!isLogin && (
            <label>Your name
              <input value={form.displayName} onChange={set('displayName')} required maxLength={100} />
              <FieldError error={error} field="displayName" />
            </label>
          )}
          <label>Email
            <input type="email" value={form.email} onChange={set('email')} required autoComplete="email" />
            <FieldError error={error} field="email" />
          </label>
          <label>Password
            <input type="password" value={form.password} onChange={set('password')} required
                   minLength={isLogin ? undefined : 8} autoComplete={isLogin ? 'current-password' : 'new-password'} />
            <FieldError error={error} field="password" />
          </label>
          <Alert error={error && !Object.keys(error.fieldErrors || {}).length ? error : null} />
          <button className="btn btn-primary" disabled={busy}>{busy ? 'Please wait…' : isLogin ? 'Log in' : 'Sign up'}</button>
        </form>
        {isLogin && (
          <button className="btn btn-ghost full" disabled={busy} onClick={(e) => submit(e, true)}>
            Try the demo account
          </button>
        )}
        <p className="muted small center">
          {isLogin ? <>No account? <Link to="/register">Sign up</Link></> : <>Have an account? <Link to="/login">Log in</Link></>}
        </p>
      </section>
    </div>
  );
}
