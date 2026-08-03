import { useEffect, useState } from "react";
import { fetchRecentJobs } from "./api";
import StatusBadge from "./StatusBadge";

const POLL_INTERVAL_MS = 2000;
const LIMIT = 20;

export default function RecentJobsFeed({ onSelectJob, refreshToken }) {
  const [jobs, setJobs] = useState([]);
  const [error, setError] = useState(null);

  useEffect(() => {
    let cancelled = false;

    async function poll() {
      try {
        const data = await fetchRecentJobs(LIMIT);
        if (!cancelled) {
          setJobs(data);
          setError(null);
        }
      } catch (err) {
        if (!cancelled) setError(err.message);
      }
    }

    poll();
    const id = setInterval(poll, POLL_INTERVAL_MS);
    return () => {
      cancelled = true;
      clearInterval(id);
    };
  }, [refreshToken]);

  return (
    <div className="panel">
      <h2>Recent jobs</h2>
      {error && <p className="field-error">{error}</p>}
      {jobs.length === 0 && !error && <p className="chart-placeholder-inline">No jobs yet.</p>}
      {jobs.length > 0 && (
        <table className="jobs-table">
          <thead>
            <tr>
              <th>ID</th>
              <th>Status</th>
              <th>Priority</th>
              <th>Attempts</th>
              <th>Created</th>
            </tr>
          </thead>
          <tbody>
            {jobs.map((job) => (
              <tr key={job.id} onClick={() => onSelectJob(job.id)} className="jobs-table-row">
                <td>{job.id}</td>
                <td><StatusBadge status={job.status} /></td>
                <td>{job.priority}</td>
                <td>{job.attempts} / {job.maxRetries}</td>
                <td>{new Date(job.createdAt).toLocaleTimeString()}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </div>
  );
}
