import { useEffect, useRef, useState } from "react";
import "./App.css";
import { fetchQueueStats } from "./api";
import StatTile from "./StatTile";
import QueueDepthChart from "./QueueDepthChart";
import SubmitJobForm from "./SubmitJobForm";
import JobLookup from "./JobLookup";
import RecentJobsFeed from "./RecentJobsFeed";

const POLL_INTERVAL_MS = 2000;
const MAX_HISTORY_POINTS = 150; // ~5 minutes at the poll interval above

export default function App() {
  const [stats, setStats] = useState(null);
  const [history, setHistory] = useState([]);
  const [error, setError] = useState(null);
  const [watchedId, setWatchedId] = useState(null);
  const [feedRefreshToken, setFeedRefreshToken] = useState(0);
  const historyRef = useRef([]);

  useEffect(() => {
    let cancelled = false;

    async function poll() {
      try {
        const data = await fetchQueueStats();
        if (cancelled) return;
        setStats(data);
        setError(null);
        const point = {
          time: new Date().toLocaleTimeString(),
          pending: data.pending,
          inFlight: data.inFlight,
        };
        historyRef.current = [...historyRef.current, point].slice(-MAX_HISTORY_POINTS);
        setHistory(historyRef.current);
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
  }, []);

  function handleJobSubmitted(job) {
    setWatchedId(job.id);
    setFeedRefreshToken((n) => n + 1);
  }

  return (
    <div className="dashboard">
      <header>
        <h1>Task Queue Dashboard</h1>
        <p className="subtitle">Live queue depth, polled every {POLL_INTERVAL_MS / 1000}s</p>
      </header>

      {error && (
        <div className="error-banner">
          Couldn't reach the API ({error}). Retrying every {POLL_INTERVAL_MS / 1000}s…
        </div>
      )}

      <div className="stat-grid">
        <StatTile label="Pending" value={stats?.pending ?? "–"} />
        <StatTile label="In flight" value={stats?.inFlight ?? "–"} />
        <StatTile label="Completed" value={stats?.completedLastFiveMinutes ?? "–"} sublabel="last 5 min" />
        <StatTile label="Failed" value={stats?.failedLastFiveMinutes ?? "–"} sublabel="last 5 min" />
        <StatTile
          label="Avg processing time"
          value={stats?.avgProcessingTimeSeconds != null ? `${stats.avgProcessingTimeSeconds.toFixed(2)}s` : "–"}
        />
      </div>

      <div className="chart-card">
        <h2>Queue depth over time</h2>
        <QueueDepthChart history={history} />
      </div>

      <div className="panel-grid">
        <SubmitJobForm onSubmitted={handleJobSubmitted} />
        <JobLookup watchedId={watchedId} onWatchedIdChange={setWatchedId} />
      </div>

      <RecentJobsFeed onSelectJob={setWatchedId} refreshToken={feedRefreshToken} />
    </div>
  );
}
