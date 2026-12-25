<script>
  import { onMount } from 'svelte';
  import StateBlock from '../../core/StateBlock.svelte';
  import { ownershipApi } from './ownershipApi.js';
  import { positionLabel } from './ownershipFormat.js';

  export let isAdmin = false;

  const PAGE_SIZE = 25;
  const OUTCOMES = ['APPROVED', 'REJECTED', 'WITHDRAWN', 'SUPERSEDED'];
  const NO_OWNER = 'none';

  let teams = [];
  let clusters = [];
  let filters = { topic: '', cluster: '', requester: '', requestingTeamId: '', owningTeamId: '', outcome: '', type: '', from: '', to: '', byRequestDate: false };
  let page = 0;
  let result = { items: [], total: 0, page: 0, size: PAGE_SIZE };
  let detail = null;
  let loading = true;
  let error = null;

  $: pages = Math.max(1, Math.ceil(result.total / PAGE_SIZE));

  function apiFilters() {
    const { owningTeamId, ...rest } = filters;
    return { ...rest, owningTeamId: owningTeamId === NO_OWNER ? '' : owningTeamId, noOwningTeam: owningTeamId === NO_OWNER };
  }

  async function search(toPage = 0) {
    loading = true;
    error = null;
    page = toPage;
    try {
      result = await ownershipApi.archive({ ...apiFilters(), page, size: PAGE_SIZE });
    } catch (e) {
      error = e.message;
    } finally {
      loading = false;
    }
  }

  async function open(request) {
    try {
      detail = await ownershipApi.detail(request.id);
    } catch (e) {
      error = e.message;
    }
  }

  onMount(async () => {
    [teams, clusters] = await Promise.all([
      ownershipApi.teamOptions(true).catch(() => []),
      fetch('/api/registry/clusters').then((r) => (r.ok ? r.json() : [])).catch(() => []),
    ]);
    await search();
  });
</script>

<form class="card" on:submit|preventDefault={() => search(0)}>
  <div class="toolbar own-filters">
    <div class="field"><label for="ar-topic">Topic contains</label><input id="ar-topic" name="topic" autocomplete="off" bind:value={filters.topic} /></div>
    <div class="field"><label for="ar-cluster">Cluster</label>
      <select id="ar-cluster" name="cluster" bind:value={filters.cluster}><option value="">All</option>{#each clusters as c (c)}<option value={c}>{c}</option>{/each}</select></div>
    <div class="field"><label for="ar-requester">Requester</label><input id="ar-requester" name="requester" autocomplete="off" bind:value={filters.requester} /></div>
    <div class="field"><label for="ar-team">Requesting team</label>
      <select id="ar-team" name="requestingTeamId" bind:value={filters.requestingTeamId}><option value="">All</option>
        {#each teams as t (t.id)}<option value={t.id}>{t.name}{t.deleted ? ' (deleted)' : ''}</option>{/each}</select></div>
    <div class="field"><label for="ar-owner">Owning team at request time</label>
      <select id="ar-owner" name="owningTeamId" bind:value={filters.owningTeamId}><option value="">All</option><option value={NO_OWNER}>None</option>
        {#each teams as t (t.id)}<option value={t.id}>{t.name}{t.deleted ? ' (deleted)' : ''}</option>{/each}</select></div>
    <div class="field"><label for="ar-outcome">Outcome</label>
      <select id="ar-outcome" name="outcome" bind:value={filters.outcome}><option value="">All</option>{#each OUTCOMES as o (o)}<option value={o}>{o.toLowerCase()}</option>{/each}</select></div>
    <div class="field"><label for="ar-type">Type</label>
      <select id="ar-type" name="type" bind:value={filters.type}><option value="">All</option><option value="TAKE">take</option><option value="HANDOVER">handover</option></select></div>
    <div class="field"><label for="ar-from">From ({filters.byRequestDate ? 'request' : 'decision'} date)</label><input id="ar-from" name="from" type="date" bind:value={filters.from} /></div>
    <div class="field"><label for="ar-to">To</label><input id="ar-to" name="to" type="date" bind:value={filters.to} /></div>
    <label class="enable-row"><input type="checkbox" name="byRequestDate" bind:checked={filters.byRequestDate} /> Use request date</label>
  </div>
  <div class="toolbar">
    <button type="submit" class="btn btn-sm btn-primary">Search</button>
    <a class="btn btn-sm" href={ownershipApi.archiveExportUrl(apiFilters())} download="ownership-archive.csv">Export CSV</a>
    {#if !isAdmin}<span class="muted">Only requests your teams took part in.</span>{/if}
  </div>
</form>

{#if error}<p class="msg error" role="alert">{error}</p>{/if}

{#if loading}
  <StateBlock kind="loading" message="Searching…" inline />
{:else if result.items.length === 0}
  <div class="own-empty">
    <StateBlock kind="empty" title="No archived requests match" message="Decided requests appear here. Widen or clear the filters to see more." inline />
  </div>
{:else}
  <div class="own-table-wrap"><table>
    <thead><tr><th>Decided</th><th>Outcome</th><th>Topic</th><th>Type</th><th>Requesting team</th><th>Owner then</th><th>Requester</th><th></th></tr></thead>
    <tbody>
      {#each result.items as r (r.id)}
        <tr>
          <td>{new Date(r.outcome.decidedAt).toLocaleString()}</td>
          <td><span class="own-badge {r.outcome.state.toLowerCase()}">{r.outcome.state.toLowerCase()}</span></td>
          <td class="own-topic" translate="no">{r.cluster} / {r.topic}</td>
          <td>{r.type === 'TAKE' ? 'take' : 'handover'}</td>
          <td><span class="own-chip team">{r.initiator.name}</span></td>
          <td>{#if r.ownerAtRequest}<span class="own-chip team">{r.ownerAtRequest.name}</span>{:else}—{/if}</td>
          <td>{r.requesterName}</td>
          <td><button type="button" class="btn btn-xs" on:click={() => open(r)}>Details</button></td>
        </tr>
      {/each}
    </tbody>
  </table></div>
  <div class="toolbar own-spread">
    <button type="button" class="btn btn-xs" disabled={page === 0} on:click={() => search(page - 1)}>Previous</button>
    <span>Page {page + 1} of {pages} · {result.total} requests</span>
    <button type="button" class="btn btn-xs" disabled={page + 1 >= pages} on:click={() => search(page + 1)}>Next</button>
  </div>
{/if}

{#if detail}
  <section class="card" aria-label="Request {detail.request.id}">
    <header class="toolbar">
      <strong>Request #{detail.request.id} — <span class="own-topic" translate="no">{detail.request.cluster} / {detail.request.topic}</span></strong>
      <button type="button" class="btn btn-xs btn-ghost" on:click={() => (detail = null)}>Close</button>
    </header>
    <p><strong>Reason:</strong> {detail.request.reason}</p>
    <p>Requested by {detail.request.requesterName} for {detail.request.initiator.name} on {new Date(detail.request.createdAt).toLocaleString()}.</p>
    <h4>Counterparty decisions</h4>
    {#if detail.counterpartyDecisions.length === 0}<p class="muted">None.</p>{/if}
    <ul>
      {#each detail.counterpartyDecisions as d}
        <li>{new Date(d.decidedAt).toLocaleString()} — {positionLabel(d)}{d.comment ? `: “${d.comment}”` : ''}</li>
      {/each}
    </ul>
    <h4>Decision</h4>
    <p><span class="own-badge {detail.request.outcome.state.toLowerCase()}">{detail.request.outcome.state.toLowerCase()}</span> by {detail.request.outcome.actorName}
      on {new Date(detail.request.outcome.decidedAt).toLocaleString()}{detail.request.outcome.comment ? `: “${detail.request.outcome.comment}”` : ''}</p>
    {#if detail.request.outcome.supersededByRequestId}<p>Superseded by request #{detail.request.outcome.supersededByRequestId}.</p>{/if}
    {#if detail.supersededRequests.length}<p>Closed as superseded: {detail.supersededRequests.map((s) => `#${s.id}`).join(', ')}.</p>{/if}
    {#if detail.batchSiblings.length}<p>Same batch: {detail.batchSiblings.map((s) => `#${s.id} ${s.topic} (${s.state.toLowerCase()})`).join(', ')}.</p>{/if}
  </section>
{/if}

<style>
  .own-filters { align-items: flex-end; }
  .own-filters :global(.field) { min-width: 140px; }
</style>
