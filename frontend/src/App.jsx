import { Link, Navigate, NavLink, Route, Routes, useLocation } from 'react-router-dom';
import { useAuth } from './auth.jsx';
import ApplicationPage from './pages/ApplicationPage.jsx';
import AuthPage from './pages/AuthPage.jsx';
import BoardPage from './pages/BoardPage.jsx';
import ListPage from './pages/ListPage.jsx';
import NewApplicationPage from './pages/NewApplicationPage.jsx';
import SettingsPage from './pages/SettingsPage.jsx';
import StatsPage from './pages/StatsPage.jsx';
import TodayPage from './pages/TodayPage.jsx';

function RequireAuth({ children }) {
  const { user, loading } = useAuth();
  const location = useLocation();
  if (loading) return <div className="page-loading">Loading…</div>;
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />;
  return children;
}

function NavBar() {
  const { user, logout } = useAuth();
  return (
    <header className="navbar">
      <Link to="/" className="brand"><span className="brand-mark">◆</span> Job Application Tracker</Link>
      {user && (
        <>
          <nav className="nav-links">
            <NavLink to="/" end>Today</NavLink>
            <NavLink to="/board">Board</NavLink>
            <NavLink to="/applications" end>All applications</NavLink>
            <NavLink to="/stats">Statistics</NavLink>
          </nav>
          <nav className="nav-right">
            <Link to="/applications/new" className="btn btn-primary btn-small">+ Add job</Link>
            <NavLink to="/settings" className="small">{user.displayName}</NavLink>
            <button className="btn btn-ghost btn-small" onClick={logout}>Log out</button>
          </nav>
        </>
      )}
    </header>
  );
}

export default function App() {
  const page = (el) => <RequireAuth>{el}</RequireAuth>;
  const { pathname } = useLocation();
  return (
    <>
      <NavBar />
      <main className={`container${pathname === '/board' ? ' container-wide' : ''}`}>
        <Routes>
          <Route path="/login" element={<AuthPage mode="login" />} />
          <Route path="/register" element={<AuthPage mode="register" />} />
          <Route path="/" element={page(<TodayPage />)} />
          <Route path="/board" element={page(<BoardPage />)} />
          <Route path="/applications" element={page(<ListPage />)} />
          <Route path="/applications/new" element={page(<NewApplicationPage />)} />
          <Route path="/applications/:id" element={page(<ApplicationPage />)} />
          <Route path="/stats" element={page(<StatsPage />)} />
          <Route path="/settings" element={page(<SettingsPage />)} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>
      <footer className="footer">Job Application Tracker · Spring Boot + React portfolio project</footer>
    </>
  );
}
