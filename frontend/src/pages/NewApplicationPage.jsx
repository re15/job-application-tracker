import { useNavigate } from 'react-router-dom';
import { api } from '../api.js';
import ApplicationForm from '../components/ApplicationForm.jsx';

export default function NewApplicationPage() {
  const navigate = useNavigate();
  return (
    <div className="stack-lg narrow">
      <div>
        <h1>Add a job</h1>
        <p className="muted">Choose "Applied" if you've already sent it: the date is filled in and a follow-up
          reminder is scheduled for you.</p>
      </div>
      <div className="card">
        <ApplicationForm showStatus submitLabel="Add to board"
          onCancel={() => navigate(-1)}
          onSubmit={async (body) => {
            const created = await api('/api/applications', { method: 'POST', body });
            navigate(`/applications/${created.id}`, { replace: true });
          }} />
      </div>
    </div>
  );
}
