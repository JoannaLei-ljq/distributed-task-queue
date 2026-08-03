const API_BASE_URL = import.meta.env.VITE_API_URL ?? "http://localhost:8080";

export async function fetchQueueStats() {
  const response = await fetch(`${API_BASE_URL}/queue/stats`);
  if (!response.ok) {
    throw new Error(`GET /queue/stats failed: ${response.status}`);
  }
  return response.json();
}

export async function fetchJob(id) {
  const response = await fetch(`${API_BASE_URL}/jobs/${id}`);
  if (!response.ok) {
    if (response.status === 404) throw new Error(`Job ${id} not found`);
    throw new Error(`GET /jobs/${id} failed: ${response.status}`);
  }
  return response.json();
}

export async function fetchRecentJobs(limit = 20) {
  const response = await fetch(`${API_BASE_URL}/jobs?limit=${limit}`);
  if (!response.ok) {
    throw new Error(`GET /jobs failed: ${response.status}`);
  }
  return response.json();
}

export async function submitJob({ payload, priority, maxRetries }) {
  const response = await fetch(`${API_BASE_URL}/jobs`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ payload, priority, maxRetries }),
  });
  if (!response.ok) {
    const body = await response.json().catch(() => null);
    throw new Error(body?.error ?? `POST /jobs failed: ${response.status}`);
  }
  return response.json();
}

// FAILED is not terminal here — a failed job retries automatically after its
// backoff window (see JobRepository#findNextClaimableJobId on the backend),
// so the lookup panel must keep polling through FAILED, not stop on it.
export const TERMINAL_STATUSES = ["COMPLETED", "DEAD_LETTER"];
