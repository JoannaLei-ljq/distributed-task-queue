import {
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";

export default function QueueDepthChart({ history }) {
  if (history.length < 2) {
    return <div className="chart-placeholder">Collecting data…</div>;
  }

  return (
    <ResponsiveContainer width="100%" height={320}>
      <LineChart data={history} margin={{ top: 8, right: 24, bottom: 8, left: 0 }}>
        <CartesianGrid strokeDasharray="3 3" stroke="var(--border)" />
        <XAxis dataKey="time" stroke="var(--text)" tick={{ fontSize: 12 }} />
        <YAxis allowDecimals={false} stroke="var(--text)" tick={{ fontSize: 12 }} />
        <Tooltip
          contentStyle={{
            background: "var(--code-bg)",
            border: "1px solid var(--border)",
            borderRadius: 8,
          }}
        />
        <Legend />
        <Line
          type="monotone"
          dataKey="pending"
          name="Pending"
          stroke="#f5a623"
          dot={false}
          isAnimationActive={false}
          strokeWidth={2}
        />
        <Line
          type="monotone"
          dataKey="inFlight"
          name="In flight"
          stroke="#4a90d9"
          dot={false}
          isAnimationActive={false}
          strokeWidth={2}
        />
      </LineChart>
    </ResponsiveContainer>
  );
}
