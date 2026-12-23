import { writable } from 'svelte/store';

const OWNERSHIP = '/api/ownership';
const ADMIN = '/api/admin/ownership';

/** Whether the optional topic ownership feature is on; the Teams, Requests, Archive and History views and the owner column depend on it. */
export const ownershipStatus = writable({ loaded: false, enabled: false });

export async function loadOwnershipStatus() {
  try {
    const res = await fetch(`${OWNERSHIP}/status`);
    const body = res.ok ? await res.json() : { enabled: false };
    ownershipStatus.set({ loaded: true, enabled: body.enabled === true });
  } catch {
    ownershipStatus.set({ loaded: true, enabled: false });
  }
}

/** Query string from the given params, leaving out the empty ones; '' when none is left. */
export function queryString(params) {
  const search = new URLSearchParams();
  for (const [name, value] of Object.entries(params)) {
    if (value === null || value === undefined || value === '' || value === false) continue;
    search.set(name, String(value));
  }
  const text = search.toString();
  return text ? `?${text}` : '';
}

const CSRF_COOKIE_NAME = 'XSRF-TOKEN';
const CSRF_HEADER_NAME = 'X-XSRF-TOKEN';

function csrfToken() {
  const prefix = `${CSRF_COOKIE_NAME}=`;
  const cookie = document.cookie.split('; ').find((entry) => entry.startsWith(prefix));
  return cookie ? decodeURIComponent(cookie.substring(prefix.length)) : undefined;
}

function requestHeaders(hasBody) {
  const headers = {};
  if (hasBody) headers['Content-Type'] = 'application/json';
  const token = csrfToken();
  if (token) headers[CSRF_HEADER_NAME] = token;
  return headers;
}

/** Calls the backend and returns the parsed JSON (undefined for an empty answer); throws the backend's reason on failure. */
export async function call(path, { method = 'GET', body } = {}) {
  const res = await fetch(path, {
    method,
    headers: requestHeaders(body !== undefined),
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (!res.ok) {
    const problem = await res.json().catch(() => ({}));
    throw new Error(problem.message || `HTTP ${res.status}`);
  }
  const text = await res.text();
  return text ? JSON.parse(text) : undefined;
}

export const ownershipApi = {
  myTeams: () => call(`${OWNERSHIP}/teams`),
  teamOptions: (includeDeleted = false) => call(`${OWNERSHIP}/team-options${queryString({ includeDeleted })}`),
  owners: (cluster, { teamId, mine } = {}) => call(`${OWNERSHIP}/owners${queryString({ cluster, teamId, mine })}`),
  ownerOfTopic: async (cluster, topic) => {
    try {
      return await call(`${OWNERSHIP}/owners/topic${queryString({ cluster, topic })}`);
    } catch {
      return null;
    }
  },
  createRequest: (body) => call(`${OWNERSHIP}/requests`, { method: 'POST', body }),
  pending: (waitingForMe) => call(`${OWNERSHIP}/requests${queryString({ waitingForMe })}`),
  counters: () => call(`${OWNERSHIP}/requests/counters`),
  detail: (id) => call(`${OWNERSHIP}/requests/${id}`),
  decide: (id, decision, comment) => call(`${OWNERSHIP}/requests/${id}/decisions`, { method: 'POST', body: { decision, comment } }),
  decideBatch: (batchId, decision, comment) =>
    call(`${OWNERSHIP}/batches/${batchId}/decisions`, { method: 'POST', body: { decision, comment } }),
  withdraw: (id, comment) => call(`${OWNERSHIP}/requests/${id}/withdrawals`, { method: 'POST', body: { comment } }),
  archive: (filters) => call(`${OWNERSHIP}/archive${queryString(filters)}`),
  archiveExportUrl: (filters) => `${OWNERSHIP}/archive/export${queryString(filters)}`,

  adminTeams: () => call(`${ADMIN}/teams`),
  createTeam: (name) => call(`${ADMIN}/teams`, { method: 'POST', body: { name } }),
  renameTeam: (id, name) => call(`${ADMIN}/teams/${id}`, { method: 'PUT', body: { name } }),
  deleteTeam: (id) => call(`${ADMIN}/teams/${id}`, { method: 'DELETE' }),
  linkGroups: (id, groups) => call(`${ADMIN}/teams/${id}/groups`, { method: 'PUT', body: { groups } }),
  addMember: (id, userId) => call(`${ADMIN}/teams/${id}/members`, { method: 'POST', body: { userId } }),
  removeMember: (id, userId) => call(`${ADMIN}/teams/${id}/members/${encodeURIComponent(userId)}`, { method: 'DELETE' }),
  findUsers: (query) => call(`${ADMIN}/users${queryString({ query })}`),
  competitors: (id) => call(`${ADMIN}/requests/${id}/competitors`),
  approve: (id, comment) => call(`${ADMIN}/requests/${id}/decisions`, { method: 'POST', body: { decision: 'APPROVE', comment } }),
  reject: (id, comment) => call(`${ADMIN}/requests/${id}/decisions`, { method: 'POST', body: { decision: 'REJECT', comment } }),
  approveBatch: (batchId, comment) => call(`${ADMIN}/batches/${batchId}/decisions`, { method: 'POST', body: { decision: 'APPROVE', comment } }),
  rejectBatch: (batchId, comment) => call(`${ADMIN}/batches/${batchId}/decisions`, { method: 'POST', body: { decision: 'REJECT', comment } }),
  adminOwners: (cluster) => call(`${ADMIN}/owners${queryString({ cluster })}`),
  assign: (cluster, topics, teamId, comment) =>
    call(`${ADMIN}/owners`, { method: 'PUT', body: { topics: { cluster, topics }, teamId, comment } }),
  clear: (cluster, topics, comment) => call(`${ADMIN}/owners`, { method: 'DELETE', body: { topics: { cluster, topics }, comment } }),
  purge: (cluster, topic, comment) => call(`${ADMIN}/clusters/${encodeURIComponent(cluster)}/topics/${encodeURIComponent(topic)}/owner`, { method: 'DELETE', body: { comment } }),
  history: (cluster, topic) => call(`${ADMIN}/history${queryString({ cluster, topic })}`),
};
