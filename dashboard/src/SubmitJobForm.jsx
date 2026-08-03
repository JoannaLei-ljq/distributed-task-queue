import { useState } from "react";
import { submitJob } from "./api";

const DEFAULT_PAYLOAD = '{\n  "task": "send_email",\n  "to": "test@example.com"\n}';

export default function SubmitJobForm({ onSubmitted }) {
  const [payloadText, setPayloadText] = useState(DEFAULT_PAYLOAD);
  const [priority, setPriority] = useState(3);
  const [maxRetries, setMaxRetries] = useState(3);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState(null);
  const [lastSubmitted, setLastSubmitted] = useState(null);

  async function handleSubmit(e) {
    e.preventDefault();
    setError(null);

    let payload;
    try {
      payload = JSON.parse(payloadText);
    } catch {
      setError("Payload must be valid JSON");
      return;
    }

    setSubmitting(true);
    try {
      const job = await submitJob({ payload, priority: Number(priority), maxRetries: Number(maxRetries) });
      setLastSubmitted(job);
      onSubmitted?.(job);
    } catch (err) {
      setError(err.message);
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <form className="panel" onSubmit={handleSubmit}>
      <h2>Submit a job</h2>

      <label className="field">
        <span>Payload (JSON)</span>
        <textarea
          value={payloadText}
          onChange={(e) => setPayloadText(e.target.value)}
          rows={5}
          spellCheck={false}
        />
      </label>

      <div className="field-row">
        <label className="field">
          <span>Priority (1-5)</span>
          <select value={priority} onChange={(e) => setPriority(e.target.value)}>
            {[1, 2, 3, 4, 5].map((p) => (
              <option key={p} value={p}>{p}</option>
            ))}
          </select>
        </label>

        <label className="field">
          <span>Max retries</span>
          <input
            type="number"
            min={0}
            max={20}
            value={maxRetries}
            onChange={(e) => setMaxRetries(e.target.value)}
          />
        </label>
      </div>

      <button type="submit" disabled={submitting}>
        {submitting ? "Submitting…" : "Submit job"}
      </button>

      {error && <p className="field-error">{error}</p>}
      {lastSubmitted && !error && (
        <p className="field-success">
          Submitted job #{lastSubmitted.id} ({lastSubmitted.status})
        </p>
      )}
    </form>
  );
}
