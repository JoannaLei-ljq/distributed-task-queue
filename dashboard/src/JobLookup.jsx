import { useEffect, useRef, useState } from "react";
import { fetchJob, TERMINAL_STATUSES } from "./api";
import StatusBadge from "./StatusBadge";

const POLL_INTERVAL_MS = 2000;

export default function JobLookup({ watchedId, onWatchedIdChange }) {
  const [inputValue, setInputValue] = useState(watchedId ? String(watchedId) : "");
  const [job, setJob] = useState(null);
  const [error, setError] = useState(null);
  const intervalRef = useRef(null);

  useEffect(() => {
    setInputValue(watchedId ? String(watchedId) : "");
  }, [watchedId]);

  useEffect(() => {
    clearInterval(intervalRef.current);
    if (watchedId == null) {
      setJob(null);
      setError(null);
      return;
    }

    let cancelled = false;

    async function poll() {
      try {
        const data = await fetchJob(watchedId);
        if (cancelled) return;
        setJob(data);
        setError(null);
        if (TERMINAL_STATUSES.includes(data.status)) {
          clearInterval(intervalRef.current);
        }
      } catch (err) {
        if (!cancelled) {
          setError(err.message);
          clearInterval(intervalRef.current);
        }
      }
    }

    poll();
    intervalRef.current = setInterval(poll, POLL_INTERVAL_MS);
    return () => {
      cancelled = true;
      clearInterval(intervalRef.current);
    };
  }, [watchedId]);

  function handleSearch(e) {
    e.preventDefault();
    const id = Number(inputValue);
    if (!Number.isInteger(id) || id <= 0) {
      setError("Enter a valid job id");
      return;
    }
    onWatchedIdChange(id);
  }

  return (
    <div className="panel">
      <h2>Look up a job</h2>
      <form className="lookup-form" onSubmit={handleSearch}>
        <input
          type="number"
          min={1}
          placeholder="Job id"
          value={inputValue}
          onChange={(e) => setInputValue(e.target.value)}
        />
        <button type="submit">Look up</button>
      </form>

      {error && <p className="field-error">{error}</p>}

      {job && !error && (
        <dl className="job-detail">
          <div><dt>ID</dt><dd>{job.id}</dd></div>
          <div><dt>Status</dt><dd><StatusBadge status={job.status} /></dd></div>
          <div><dt>Priority</dt><dd>{job.priority}</dd></div>
          <div><dt>Attempts</dt><dd>{job.attempts} / {job.maxRetries}</dd></div>
          <div><dt>Created</dt><dd>{new Date(job.createdAt).toLocaleTimeString()}</dd></div>
          {job.startedAt && <div><dt>Started</dt><dd>{new Date(job.startedAt).toLocaleTimeString()}</dd></div>}
          {job.completedAt && <div><dt>Completed</dt><dd>{new Date(job.completedAt).toLocaleTimeString()}</dd></div>}
          {job.errorMessage && <div><dt>Error</dt><dd>{job.errorMessage}</dd></div>}
        </dl>
      )}
    </div>
  );
}
