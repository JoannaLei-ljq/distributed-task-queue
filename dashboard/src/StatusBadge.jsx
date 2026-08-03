const COLORS = {
  PENDING: "#f5a623",
  RUNNING: "#4a90d9",
  COMPLETED: "#2ea043",
  FAILED: "#d1453b",
  DEAD_LETTER: "#6b6375",
};

export default function StatusBadge({ status }) {
  const color = COLORS[status] ?? "#6b6375";
  return (
    <span
      className="status-badge"
      style={{ color, borderColor: color, background: `${color}1a` }}
    >
      {status}
    </span>
  );
}
